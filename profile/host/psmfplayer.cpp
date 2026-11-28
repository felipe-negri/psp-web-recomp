// scePsmfPlayer for the web profile. In the browser a movie is really played:
// profile/web/psmf.js reads the PSMF (an MPEG program stream), decodes its H.264
// video with WebCodecs and hands back the frame due now, which is written into
// the guest's display buffer; its ATRAC3+ audio frames are decoded here with the
// runtime's ATRAC3+ decoder. The native runner has no video decoder: there a
// movie "plays" black and silent for the length its header gives. Either way
// games see the states they expect (created, standby, playing, finished) and run
// their movie loops normally (Tekken 6's title screen is a movie waiting for Start).

#include "kernel.hpp"

#include "at3_decoders.h"
#include "webfs.hpp"

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <functional>
#include <map>
#include <memory>

#ifdef __EMSCRIPTEN__
#include <emscripten.h>
#endif

namespace pspweb {

namespace {
constexpr std::uint32_t kStatusNone = 0x0u;
constexpr std::uint32_t kStatusInitialized = 0x1u;
constexpr std::uint32_t kStatusStandby = 0x2u;
constexpr std::uint32_t kStatusPlaying = 0x4u;
constexpr std::uint32_t kStatusPlayingFinished = 0x200u;
constexpr std::uint32_t kErrorNoMoreData = 0x8061600Cu;
constexpr std::uint32_t kAudioSamples = 2048u; // per GetAudioData, stereo 16-bit
constexpr std::uint64_t kFallbackUs = 5'000'000u;

struct Player {
    std::uint32_t status{};
    std::uint32_t pixel_format{3u}; // GE format of the display buffer (8888 unless configured)
    std::uint64_t length_us{kFallbackUs};
    std::uint64_t started_us{};
    bool streaming{}; // the browser is reading and decoding it
    std::uint32_t last_pts{};
    ATRAC3PContext *atrac{};
    int atrac_align{};
    ~Player() {
        if (atrac != nullptr) atrac3p_free(atrac);
    }
};

// The header's presentation start and end (6-byte big-endian, 90 kHz).
std::uint64_t header_length_us(const std::filesystem::path &path) {
    std::ifstream in(path, std::ios::binary);
    std::uint8_t h[0x60]{};
    if (!in.read(reinterpret_cast<char *>(h), sizeof h) || h[0] != 'P' || h[1] != 'S' || h[2] != 'M' || h[3] != 'F')
        return kFallbackUs;
    auto read48 = [&h](int at) {
        std::uint64_t v = 0u;
        for (int i = 0; i < 6; ++i) v = (v << 8u) | h[at + i];
        return v;
    };
    const std::uint64_t start = read48(0x54), end = read48(0x5A);
    return end > start ? (end - start) * 100u / 9u : kFallbackUs;
}
} // namespace

#ifdef __EMSCRIPTEN__
EM_JS(void, psmf_open, (std::uint32_t id, const char *url), { Module.psmf.open(id, UTF8ToString(url)); });
EM_JS(void, psmf_close, (std::uint32_t id), { Module.psmf.close(id); });
EM_JS(int, psmf_state, (std::uint32_t id), { return Module.psmf.state(id); });
EM_JS(double, psmf_video, (std::uint32_t id, double ms, std::uint8_t *dst, int stride, int format),
      { return Module.psmf.video(id, ms, dst, stride, format); });
EM_JS(int, psmf_audio, (std::uint32_t id, std::uint8_t *dst, int max), { return Module.psmf.audio(id, dst, max); });
#endif

void Kernel::install_psmfplayer() {
    auto &m = rt_.memory();
    auto players = std::make_shared<std::map<std::uint32_t, Player>>(); // by player address
    psmfplayer_ = players;
    auto add = [this](std::uint32_t nid, const char *name, std::function<std::uint32_t(Ctx &)> body) {
        static const bool trace = std::getenv("PSPWEB_TRACE_HLE") != nullptr;
        rt_.register_hle("scePsmfPlayer", nid, [body, name](psprecomp::Runtime &, Ctx &ctx) {
            const std::uint32_t a0 = ctx.gpr[4], a1 = ctx.gpr[5], a2 = ctx.gpr[6];
            const std::uint32_t result = body(ctx);
            if (trace) std::fprintf(stderr, "[psmfplayer] %s(0x%X, 0x%X, 0x%X) -> 0x%X\n", name, a0, a1, a2, result);
            finish(ctx, result);
        });
        rt_.nids().add("scePsmfPlayer", nid, name);
        char key[48];
        std::snprintf(key, sizeof key, "scePsmfPlayer:0x%08X", nid);
        registered_.insert(key);
    };
    auto stop_stream = [](std::uint32_t id, Player &p) {
#ifdef __EMSCRIPTEN__
        if (p.streaming) psmf_close(id);
#else
        (void)id;
#endif
        p.streaming = false;
    };
    auto set = [players](std::uint32_t status) {
        return [players, status](Ctx &ctx) {
            (*players)[ctx.gpr[4]].status = status;
            return 0u;
        };
    };
    // SetPsmf*(player, path)
    auto set_psmf = [this, players, stop_stream](Ctx &ctx) {
        const std::uint32_t id = ctx.gpr[4];
        Player &p = (*players)[id];
        stop_stream(id, p);
        p.status = kStatusStandby;
        const std::string psp_path = read_string(ctx.gpr[5]);
        std::string relative;
        const WebFile *file = webfs_ && disc_relative(psp_path, relative) ? webfs_->find(relative) : nullptr;
#ifdef __EMSCRIPTEN__
        if (file != nullptr && !file->directory) {
            psmf_open(id, (webfs_->url_prefix() + "/" + file->path).c_str());
            p.streaming = true;
        }
#endif
        if (file == nullptr) p.length_us = header_length_us(host_path(psp_path));
        return 0u;
    };
    auto ok = [](Ctx &) { return 0u; };

    add(0x235D8787u, "scePsmfPlayerCreate", set(kStatusInitialized));
    add(0x9B71A274u, "scePsmfPlayerDelete", [players, stop_stream](Ctx &ctx) {
        const auto it = players->find(ctx.gpr[4]);
        if (it != players->end()) stop_stream(it->first, it->second);
        players->erase(ctx.gpr[4]);
        return 0u;
    });
    add(0x3D6D25A9u, "scePsmfPlayerSetPsmf", set_psmf);
    add(0x58B83577u, "scePsmfPlayerSetPsmfCB", set_psmf);
    add(0x76C0F4AEu, "scePsmfPlayerSetPsmfOffset", set_psmf);
    add(0xA72DB4F9u, "scePsmfPlayerSetPsmfOffsetCB", set_psmf);
    add(0xE792CD94u, "scePsmfPlayerReleasePsmf", [players, stop_stream](Ctx &ctx) {
        Player &p = (*players)[ctx.gpr[4]];
        stop_stream(ctx.gpr[4], p);
        p.status = kStatusInitialized;
        return 0u;
    });
    add(0x95A84EE5u, "scePsmfPlayerStart", [this, players](Ctx &ctx) {
        Player &p = (*players)[ctx.gpr[4]];
        p.status = kStatusPlaying;
        p.started_us = now_us();
        return 0u;
    });
    add(0x1078C008u, "scePsmfPlayerStop", set(kStatusStandby));
    add(0x2BEB1569u, "scePsmfPlayerBreak", ok);
    add(0xA0B8CA55u, "scePsmfPlayerUpdate", ok);

    // Whether the movie still plays, and for how long it has.
    auto playing = [this, players](std::uint32_t id, std::uint64_t &elapsed) {
        const auto it = players->find(id);
        if (it == players->end() || it->second.status != kStatusPlaying) return false;
        Player &p = it->second;
        elapsed = now_us() - p.started_us;
#ifdef __EMSCRIPTEN__
        if (p.streaming) {
            if (psmf_state(id) == 2) p.status = kStatusPlayingFinished;
            return p.status == kStatusPlaying;
        }
#endif
        if (elapsed >= p.length_us) p.status = kStatusPlayingFinished;
        return p.status == kStatusPlaying;
    };
    add(0xF8EF08A6u, "scePsmfPlayerGetCurrentStatus", [players, playing](Ctx &ctx) {
        const auto it = players->find(ctx.gpr[4]);
        if (it == players->end()) return kStatusNone;
        std::uint64_t elapsed = 0u;
        playing(ctx.gpr[4], elapsed);
        return it->second.status;
    });
    // GetVideoData(player, {frameWidth (stride in pixels), displaybuf, displaypts})
    add(0x46F61F8Bu, "scePsmfPlayerGetVideoData", [this, &m, players, playing](Ctx &ctx) {
        std::uint64_t elapsed = 0u;
        if (!playing(ctx.gpr[4], elapsed)) return kErrorNoMoreData;
        Player &p = (*players)[ctx.gpr[4]];
#ifdef __EMSCRIPTEN__
        const std::uint32_t data = ctx.gpr[5];
        if (p.streaming && data != 0u) {
            const std::uint32_t stride = m.load32(data), buffer = m.load32(data + 4u);
            const std::uint32_t bpp = p.pixel_format == 3u ? 4u : 2u;
            const std::uint32_t bytes = stride * 272u * bpp;
            std::uint8_t *dst = stride != 0u ? m.raw_pointer(buffer, bytes) : nullptr;
            const double shown = dst != nullptr ? psmf_video(ctx.gpr[4], static_cast<double>(elapsed) / 1000.0, dst,
                                                             static_cast<int>(stride), static_cast<int>(p.pixel_format))
                                                : -1.0;
            if (shown >= 0.0) {
                p.last_pts = static_cast<std::uint32_t>(shown * 90.0);
                // The GE caches textures by what it knows was written; tell it.
                ge_worker_->post([ge = ge_.get(), buffer, bytes] { ge->cpu_wrote(buffer, bytes); });
            }
            m.store32(data + 8u, p.last_pts);
            return 0u;
        }
#endif
        (void)this;
        if (ctx.gpr[5] != 0u) m.store32(ctx.gpr[5] + 8u, static_cast<std::uint32_t>(elapsed * 9u / 100u)); // 90 kHz
        return 0u;
    });
    // GetAudioData(player, buffer): one ATRAC3+ frame as 2048 stereo 16-bit samples.
    add(0xB9848A74u, "scePsmfPlayerGetAudioData", [&m, players, playing](Ctx &ctx) {
        std::uint64_t elapsed = 0u;
        if (!playing(ctx.gpr[4], elapsed)) return kErrorNoMoreData;
        const std::uint32_t out = ctx.gpr[5];
        if (out == 0u) return 0u;
        std::uint8_t *dst = m.raw_pointer(out, kAudioSamples * 4u);
        if (dst == nullptr) return 0u;
        std::fill(dst, dst + kAudioSamples * 4u, std::uint8_t{0u});
#ifdef __EMSCRIPTEN__
        Player &p = (*players)[ctx.gpr[4]];
        static std::uint8_t frame[4096];
        const int size = p.streaming ? psmf_audio(ctx.gpr[4], frame, static_cast<int>(sizeof frame)) : 0;
        if (size > 0) {
            if (p.atrac == nullptr || p.atrac_align != size) {
                if (p.atrac != nullptr) atrac3p_free(p.atrac);
                int align = size;
                p.atrac = atrac3p_alloc(2, &align);
                p.atrac_align = size;
            }
            float left[kAudioSamples]{}, right[kAudioSamples]{};
            float *planes[2] = {left, right};
            int samples = 0;
            if (p.atrac != nullptr && atrac3p_decode_frame(p.atrac, planes, &samples, frame, size) >= 0) {
                samples = std::min(samples, static_cast<int>(kAudioSamples));
                auto clamp16 = [](float v) {
                    return static_cast<std::int16_t>(std::clamp(v * 32768.0f, -32768.0f, 32767.0f));
                };
                for (int i = 0; i < samples; ++i) {
                    const std::int16_t l = clamp16(left[i]), r = clamp16(right[i]);
                    std::memcpy(dst + i * 4, &l, 2u);
                    std::memcpy(dst + i * 4 + 2, &r, 2u);
                }
            }
        }
#else
        (void)players;
#endif
        return 0u;
    });
    add(0x3EA82A4Bu, "scePsmfPlayerGetAudioOutSize", [](Ctx &) { return kAudioSamples * 4u; });
    // ConfigPlayer(player, mode, value): mode 1 picks the pixel format of the frames.
    add(0x1E57A8E7u, "scePsmfPlayerConfigPlayer", [players](Ctx &ctx) {
        if (ctx.gpr[5] == 1u && ctx.gpr[6] <= 3u) (*players)[ctx.gpr[4]].pixel_format = ctx.gpr[6];
        return 0u;
    });
    add(0x2D0E4E0Au, "scePsmfPlayerSetTempBuf", ok);
    add(0xA3D81169u, "scePsmfPlayerChangePlayMode", ok);
    for (const std::uint32_t nid : {0x75F03FA2u, 0x85461EFFu, 0x8A9EBDCDu, 0xB8D10C56u})
        add(nid, "scePsmfPlayerSelectStream", ok);
    // Out-parameter getters: zeroed answers (no streams listed).
    auto zero_out = [&m](std::uint32_t words) {
        return [&m, words](Ctx &ctx) {
            for (std::uint32_t i = 0; ctx.gpr[5] != 0u && i < words; ++i) m.store32(ctx.gpr[5] + i * 4u, 0u);
            return 0u;
        };
    };
    add(0xDF089680u, "scePsmfPlayerGetPsmfInfo", zero_out(4u));
    add(0x3ED62233u, "scePsmfPlayerGetCurrentPts", [&m, playing](Ctx &ctx) {
        std::uint64_t elapsed = 0u;
        playing(ctx.gpr[4], elapsed);
        if (ctx.gpr[5] != 0u) m.store32(ctx.gpr[5], static_cast<std::uint32_t>(elapsed * 9u / 100u));
        return 0u;
    });
    add(0x68F07175u, "scePsmfPlayerGetCurrentAudioStream", zero_out(1u));
    add(0x9FF2B2E7u, "scePsmfPlayerGetCurrentVideoStream", zero_out(1u));
    add(0xF3EFAA91u, "scePsmfPlayerGetCurrentPlayMode", zero_out(1u));
}

} // namespace pspweb

#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <vector>
#if defined(__ARM_NEON)
#include <arm_neon.h>
#endif

// One full woven frame, UYVY, unmirrored, tightly packed, 720x480 = the calibration's
// reference image. The camera delivers its two fields stacked (rows 0..239 the first,
// 240..479 the second); both are interleaved here, as the OEM app shows the
// full height. Earlier builds kept the top field only and let the shader interpolate.
//
// Triple buffered: the producer fills its own back slot without any lock, the reader
// copies out of its own slot without any lock, and only the slot exchange is locked.
// Neither side can make the other drop a frame: the previous single buffer was guarded
// by try_lock on both ends, so a frame arriving while the GL thread was copying was
// thrown away and the previous image stayed up for a whole extra camera period.
class BirdseyeMailbox
{
public:
    static constexpr int WIDTH = 720, HEIGHT = 480, FIELD = HEIGHT / 2, STRIDE = WIDTH * 2;
    static constexpr int BYTES = STRIDE * HEIGHT;
    enum class Layout
    {
        STACKED_TOP_FIRST,
        STACKED_BOTTOM_FIRST,
        WOVEN
    };
    struct Info
    {
        int64_t capturedUs = 0;
        uint32_t sequence = 0;
    };

    BirdseyeMailbox()
    {
        for (auto &slot : slots_)
            slot.pixels.resize(BYTES);
    }

    bool submit(const uint8_t *data, int width, int height, size_t stride,
                Layout layout, int64_t capturedUs, uint32_t sequence)
    {
        // Only the capture thread submits: back_ and lastSubmittedUs_ belong to it.
        std::unique_lock<std::mutex> producer(producer_, std::try_to_lock);
        if (!producer || stopped_.load() || !data || width != WIDTH || height != HEIGHT || stride < STRIDE || capturedUs <= 0 || capturedUs <= lastSubmittedUs_)
        {
            dropped_.fetch_add(1);
            return false;
        }
        Slot &slot = slots_[back_];
        for (int y = 0; y < HEIGHT; ++y)
        {
            // Even output rows are the top field, odd rows the bottom field; line y / 2 of it.
            // TB stacks the top field first, BT stacks it second.
            const bool topField = (y & 1) == 0;
            const bool topStackedFirst = layout != Layout::STACKED_BOTTOM_FIRST;
            const int row = layout == Layout::WOVEN ? y
                                                    : (topField == topStackedFirst ? 0 : FIELD) + y / 2;
            std::memcpy(slot.pixels.data() + y * STRIDE, data + row * stride, STRIDE);
        }
        calmFields(slot.pixels.data());
        slot.info = {capturedUs, sequence};
        {
            std::lock_guard<std::mutex> lock(exchange_);
            if (stopped_.load())
                return false;
            std::swap(back_, ready_);
            fresh_ = true;
            latestUs_.store(capturedUs);
        }
        lastSubmittedUs_ = capturedUs;
        return true;
    }

    bool copy(uint8_t *destination, size_t capacity, int64_t afterUs, Info &info)
    {
        // A single GL thread reads; a second concurrent reader is refused, not queued.
        std::unique_lock<std::mutex> reader(reader_, std::try_to_lock);
        if (!reader || !destination || capacity < BYTES)
            return false;
        Info current;
        {
            std::lock_guard<std::mutex> lock(exchange_);
            if (stopped_.load())
                return false;
            if (fresh_)
            {
                std::swap(ready_, reading_);
                fresh_ = false;
            }
            current = slots_[reading_].info;
        }
        if (current.capturedUs <= afterUs)
            return false;
        // reading_ is only ever exchanged by this (reader-locked) thread, and the producer
        // never writes the slot being read, so its pixels stay put during the copy.
        std::memcpy(destination, slots_[reading_].pixels.data(), BYTES);
        info = current;
        return !stopped_.load();
    }

    // The two fields are 1/50 s apart, so whatever moves gets the teeth of a comb. Where a line of the second
    // field sticks out from both neighbours of the first the same way, it is replaced by their mean; a still
    // picture keeps its full height.
    static void calmFields(uint8_t *pixels)
    {
        constexpr int TEETH = 10;
        for (int y = 1; y + 1 < HEIGHT; y += 2)
        {
            uint8_t *line = pixels + y * STRIDE;
            const uint8_t *above = line - STRIDE, *below = line + STRIDE;
            int x = 0;
#if defined(__ARM_NEON)
            // The same rule for eight samples at a time.
            const int32x4_t limit = vdupq_n_s32(2 * TEETH), under = vdupq_n_s32(-2 * TEETH);
            for (; x + 16 <= STRIDE; x += 16)
            {
                const uint8x16_t va = vld1q_u8(above + x), vb = vld1q_u8(line + x), vc = vld1q_u8(below + x);
                const auto pair = [](uint8x16_t v) { return vreinterpretq_s32_u32(vpaddlq_u16(vshrq_n_u16(vreinterpretq_u16_u8(v), 8))); };
                const int32x4_t b = pair(vb), up = vsubq_s32(b, pair(va)), down = vsubq_s32(b, pair(vc));
                const uint32x4_t comb = vorrq_u32(vandq_u32(vcgtq_s32(up, limit), vcgtq_s32(down, limit)),
                                                  vandq_u32(vcltq_s32(up, under), vcltq_s32(down, under)));
                vst1q_u8(line + x, vbslq_u8(vreinterpretq_u8_u32(comb), vrhaddq_u8(va, vc), vb));
            }
#endif
            for (; x < STRIDE; x += 4)
            {
                // UYVY: two brightness samples share their colour, so they are judged together.
                const int a = above[x + 1] + above[x + 3], b = line[x + 1] + line[x + 3], c = below[x + 1] + below[x + 3];
                const int up = b - a, down = b - c;
                const bool comb = (up > 2 * TEETH && down > 2 * TEETH) || (up < -2 * TEETH && down < -2 * TEETH);
                if (!comb)
                    continue;
                for (int k = 0; k < 4; ++k)
                    line[x + k] = static_cast<uint8_t>((above[x + k] + below[x + k] + 1) / 2);
            }
        }
    }

    void stop()
    {
        std::lock_guard<std::mutex> lock(exchange_);
        stopped_.store(true);
        fresh_ = false;
        latestUs_.store(0);
    }
    int64_t capturedUs() const { return stopped_.load() ? 0 : latestUs_.load(); }
    int64_t dropped() const { return dropped_.load(); }

private:
    struct Slot
    {
        std::vector<uint8_t> pixels;
        Info info;
    };
    std::array<Slot, 3> slots_;
    std::mutex producer_, reader_, exchange_;
    int back_ = 0, ready_ = 1, reading_ = 2;
    bool fresh_ = false;
    int64_t lastSubmittedUs_ = 0;
    std::atomic<int64_t> latestUs_{0};
    std::atomic<bool> stopped_{false};
    std::atomic<int64_t> dropped_{0};
};

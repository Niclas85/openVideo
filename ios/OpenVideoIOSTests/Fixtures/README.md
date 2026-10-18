# Synthetic codec fixtures

These tiny, owned FFmpeg `testsrc2` patterns exercise input decoding, import and saved-project reload, edited export, output duration, full-frame decoding and visible monochrome detail on a physical iPhone.

- `hevc-sdr.mp4`: HEVC Main, 8-bit, 24 frames.
- `hevc-hlg10.mp4`: HEVC Main 10 with BT.2020 / HLG signal metadata, 24 frames. This is synthetic signal coverage; it does not establish camera-HDR color fidelity or HDR metadata preservation in the exported video.
- `h264-vfr.mp4`: H.264 with two presentation intervals (1/24 and 1/12 second). The native test asserts that intervals actually vary.

`manifest.json` records exact bytes and FFprobe stream metadata. No personal media is included. Native tests create and delete their own project storage and exported files.

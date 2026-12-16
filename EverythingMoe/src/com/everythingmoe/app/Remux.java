package com.everythingmoe.app;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A stream arrives as a transport stream, which phones play only in special players and
 * never show in a gallery. The phone's own reader can open one, so the tracks are copied
 * into an MP4 here: same picture and sound, a container every app understands, and no
 * re-encoding.
 *
 * The phone's transport-stream reader hands out AAC sound in PES chunks holding several
 * ADTS frames at once. An MP4 track needs one plain AAC access unit per sample, so those
 * chunks are split frame by frame here; writing them whole makes a file that shows one
 * picture and then sits at 0:00.
 */
final class Remux {

    private Remux() {
    }

    private static final int BUFFER_SIZE = 4 * 1024 * 1024;

    static boolean toMp4(File source, File target) {
        MediaExtractor probe = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean started = false;
        boolean ok = false;
        try {
            probe.setDataSource(source.getAbsolutePath());
            int count = probe.getTrackCount();
            if (count <= 0) {
                return false;
            }
            muxer = new MediaMuxer(target.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] out = new int[count];
            List<Integer> picked = new ArrayList<Integer>();
            List<MediaFormat> formats = new ArrayList<MediaFormat>();
            List<Boolean> videos = new ArrayList<Boolean>();
            boolean video = false;
            for (int i = 0; i < count; i++) {
                out[i] = -1;
                MediaFormat format = probe.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !(mime.startsWith("video/") || mime.startsWith("audio/"))) {
                    continue;
                }
                boolean isVideo = mime.startsWith("video/");
                out[i] = muxer.addTrack(format);
                picked.add(i);
                formats.add(format);
                videos.add(isVideo);
                video = video || isVideo;
            }
            if (!video) {
                return false;
            }
            muxer.start();
            started = true;
            for (int k = 0; k < picked.size(); k++) {
                int index = picked.get(k);
                MediaFormat format = formats.get(k);
                String mime = format.getString(MediaFormat.KEY_MIME);
                MediaExtractor extractor = new MediaExtractor();
                try {
                    extractor.setDataSource(source.getAbsolutePath());
                    if (extractor.getTrackCount() <= index) {
                        continue;
                    }
                    extractor.selectTrack(index);
                    if (!videos.get(k) && mime != null
                            && (mime.startsWith("audio/mp4a-latm") || mime.contains("aac"))) {
                        copyAac(extractor, muxer, out[index], format);
                    } else {
                        copyTrack(extractor, muxer, out[index]);
                    }
                } finally {
                    try {
                        extractor.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
            muxer.stop();
            started = false;
            ok = true;
        } catch (Throwable e) {
            ok = false;
        } finally {
            try {
                probe.release();
            } catch (Throwable ignored) {
            }
            try {
                if (muxer != null) {
                    if (started) {
                        try {
                            muxer.stop();
                        } catch (Throwable ignored) {
                        }
                    }
                    muxer.release();
                }
            } catch (Throwable ignored) {
            }
        }
        return ok && target.length() > 0;
    }

    /** Copies samples as they come, for picture tracks and sound that is already framed. */
    private static void copyTrack(MediaExtractor extractor, MediaMuxer muxer, int track)
            throws Exception {
        ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            buffer.clear();
            int size = extractor.readSampleData(buffer, 0);
            if (size < 0) {
                break;
            }
            long time = extractor.getSampleTime();
            if (time < 0) {
                time = 0;
            }
            if (size > 0) {
                info.offset = 0;
                info.size = size;
                info.presentationTimeUs = time;
                info.flags = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                buffer.position(0);
                buffer.limit(size);
                muxer.writeSampleData(track, buffer, info);
            }
            if (!extractor.advance()) {
                break;
            }
        }
    }

    /** Splits AAC PES chunks into ADTS frames, strips the headers and writes one sample each. */
    private static void copyAac(MediaExtractor extractor, MediaMuxer muxer, int track,
            MediaFormat format) throws Exception {
        int rate = 44100;
        try {
            if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                int found = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                if (found > 0) {
                    rate = found;
                }
            }
        } catch (Throwable ignored) {
        }
        ByteBuffer read = ByteBuffer.allocateDirect(BUFFER_SIZE);
        ByteBuffer out = ByteBuffer.allocateDirect(128 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long nextExpected = -1;
        long frameUs = (1024L * 1000000L + rate / 2) / rate;
        while (true) {
            read.clear();
            int size = extractor.readSampleData(read, 0);
            if (size < 0) {
                break;
            }
            long pts = extractor.getSampleTime();
            if (pts < 0) {
                pts = 0;
            }
            if (size > 0) {
                byte[] sample = new byte[size];
                read.position(0);
                read.limit(size);
                read.get(sample, 0, size);
                boolean adts = size >= 7
                        && (sample[0] & 0xFF) == 0xFF
                        && (sample[1] & 0xF0) == 0xF0;
                if (adts) {
                    long base = nextExpected >= 0 ? Math.max(pts, nextExpected) : pts;
                    int at = 0;
                    int frame = 0;
                    while (at + 7 <= size) {
                        if ((sample[at] & 0xFF) != 0xFF
                                || (sample[at + 1] & 0xF0) != 0xF0) {
                            break;
                        }
                        int header = (sample[at + 1] & 0x01) == 1 ? 7 : 9;
                        int length = ((sample[at + 3] & 0x03) << 11)
                                | ((sample[at + 4] & 0xFF) << 3)
                                | ((sample[at + 5] & 0xE0) >> 5);
                        if (length < header || at + length > size) {
                            break;
                        }
                        int payload = length - header;
                        if (payload > out.capacity()) {
                            out = ByteBuffer.allocateDirect(payload);
                        }
                        out.clear();
                        out.put(sample, at + header, payload);
                        out.position(0);
                        out.limit(payload);
                        info.offset = 0;
                        info.size = payload;
                        info.presentationTimeUs = base
                                + ((long) frame * 1024L * 1000000L + rate / 2) / rate;
                        info.flags = 0;
                        if (payload > 0) {
                            muxer.writeSampleData(track, out, info);
                        }
                        at += length;
                        frame++;
                    }
                    if (frame > 0) {
                        nextExpected = base
                                + ((long) frame * 1024L * 1000000L + rate / 2) / rate;
                    } else {
                        writeWhole(out, sample, 0, size,
                                nextExpected >= 0 ? Math.max(pts, nextExpected) : pts,
                                muxer, track, info);
                        nextExpected = (nextExpected >= 0 ? Math.max(pts, nextExpected) : pts)
                                + frameUs;
                    }
                } else {
                    long time = nextExpected >= 0 ? Math.max(pts, nextExpected) : pts;
                    writeWhole(out, sample, 0, size, time, muxer, track, info);
                    nextExpected = time + frameUs;
                }
            }
            if (!extractor.advance()) {
                break;
            }
        }
    }

    private static void writeWhole(ByteBuffer scratch, byte[] sample, int offset, int size,
            long time, MediaMuxer muxer, int track, MediaCodec.BufferInfo info) throws Exception {
        if (size <= 0) {
            return;
        }
        if (size > scratch.capacity()) {
            scratch = ByteBuffer.allocateDirect(size);
        }
        scratch.clear();
        scratch.put(sample, offset, size);
        scratch.position(0);
        scratch.limit(size);
        info.offset = 0;
        info.size = size;
        info.presentationTimeUs = time;
        info.flags = 0;
        muxer.writeSampleData(track, scratch, info);
    }
}

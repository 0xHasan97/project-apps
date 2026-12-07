package com.everythingmoe.app;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * A stream arrives as a transport stream, which phones play only in special players and
 * never show in a gallery. The phone's own reader can open one, so the tracks are copied
 * into an MP4 here: same picture and sound, a container every app understands, and no
 * re-encoding.
 */
final class Remux {

    private Remux() {
    }

    static boolean toMp4(File source, File target) {
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean started = false;
        try {
            extractor.setDataSource(source.getAbsolutePath());
            int count = extractor.getTrackCount();
            if (count <= 0) {
                return false;
            }
            muxer = new MediaMuxer(target.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] out = new int[count];
            boolean video = false;
            for (int i = 0; i < count; i++) {
                out[i] = -1;
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !(mime.startsWith("video/") || mime.startsWith("audio/"))) {
                    continue;
                }
                video = video || mime.startsWith("video/");
                out[i] = muxer.addTrack(format);
            }
            if (!video) {
                return false;
            }
            muxer.start();
            started = true;
            ByteBuffer buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (int i = 0; i < count; i++) {
                if (out[i] < 0) {
                    continue;
                }
                extractor.selectTrack(i);
                while (true) {
                    int size = extractor.readSampleData(buffer, 0);
                    if (size < 0) {
                        break;
                    }
                    info.offset = 0;
                    info.size = size;
                    info.presentationTimeUs = extractor.getSampleTime();
                    info.flags = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                            ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    muxer.writeSampleData(out[i], buffer, info);
                    if (!extractor.advance()) {
                        break;
                    }
                }
                extractor.unselectTrack(i);
            }
            return true;
        } catch (Throwable e) {
            return false;
        } finally {
            try {
                if (started) {
                    muxer.stop();
                }
            } catch (Throwable ignored) {
            }
            try {
                if (muxer != null) {
                    muxer.release();
                }
            } catch (Throwable ignored) {
            }
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }
    }
}
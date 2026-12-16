package com.everythingmoe.app;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Joins the WebM/VP9 picture and WebM/Opus sound YouTube serves as separate streams
 * into one WebM file. MediaExtractor reads compressed samples from both tracks and
 * MediaMuxer writes them back out in timestamp order without re-encoding.
 */
final class WebmMux {

    private WebmMux() {
    }

    static void mux(File videoFile, File audioFile, File outFile) throws IOException {
        MediaExtractor video = new MediaExtractor();
        MediaExtractor audio = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            video.setDataSource(videoFile.getAbsolutePath());
            audio.setDataSource(audioFile.getAbsolutePath());
            int vTrack = findTrack(video, "video/");
            int aTrack = findTrack(audio, "audio/");
            if (vTrack < 0 || aTrack < 0) {
                throw new IOException("The WebM stream has no video or sound track");
            }
            MediaFormat vFormat = video.getTrackFormat(vTrack);
            MediaFormat aFormat = audio.getTrackFormat(aTrack);
            muxer = new MediaMuxer(outFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM);
            int vOut = muxer.addTrack(vFormat);
            int aOut = muxer.addTrack(aFormat);
            muxer.start();
            video.selectTrack(vTrack);
            audio.selectTrack(aTrack);

            int capacity = 16 * 1024 * 1024;
            int vMax = maxInputSize(vFormat);
            int aMax = maxInputSize(aFormat);
            capacity = Math.max(capacity, Math.max(vMax, aMax));
            capacity = Math.min(capacity, 64 * 1024 * 1024);
            ByteBuffer buffer = ByteBuffer.allocateDirect(capacity);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            long vTime = video.getSampleTime();
            long aTime = audio.getSampleTime();
            while (vTime >= 0 || aTime >= 0) {
                boolean takeVideo = aTime < 0 || (vTime >= 0 && vTime <= aTime);
                MediaExtractor source = takeVideo ? video : audio;
                int target = takeVideo ? vOut : aOut;
                long time = takeVideo ? vTime : aTime;
                int size = source.readSampleData(buffer, 0);
                if (size < 0) {
                    if (time < 0) {
                        break;
                    }
                    throw new IOException("The WebM sample could not be read");
                }
                info.offset = 0;
                info.size = size;
                info.presentationTimeUs = time;
                info.flags = source.getSampleFlags();
                muxer.writeSampleData(target, buffer, info);
                source.advance();
                if (takeVideo) {
                    vTime = video.getSampleTime();
                } else {
                    aTime = audio.getSampleTime();
                }
            }
            muxer.stop();
        } catch (Exception e) {
            if (outFile != null && outFile.exists()) {
                outFile.delete();
            }
            if (e instanceof IOException) {
                throw (IOException) e;
            }
            String message = e.getMessage();
            throw new IOException(message == null || message.length() == 0
                    ? "Could not join the WebM streams" : message, e);
        } finally {
            try {
                video.release();
            } catch (Exception ignored) {
            }
            try {
                audio.release();
            } catch (Exception ignored) {
            }
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static int findTrack(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) {
                return i;
            }
        }
        return -1;
    }

    private static int maxInputSize(MediaFormat format) {
        try {
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                return format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }
}

package com.everythingmoe.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * YouTube serves the picture and the sound as two separate streams. This writes them
 * out as one fragmented MP4, the same layout a DASH player reads, so the saved file
 * has both and plays in any gallery app.
 */
final class Mp4Mux {

    static Source debugRead(File file) throws IOException {
        return read(file);
    }

    private static final Set<String> CONTAINERS = new HashSet<String>(Arrays.asList(
            "moov", "trak", "edts", "mdia", "minf", "stbl", "mvex", "moof", "traf",
            "dinf"));

    private Mp4Mux() {
    }

    static final class Sample {
        int duration;
        int size;
        int flags;
        int cto;
    }

    static final class Fragment {
        long base;
        long dataStart;
        long bytes;
        final List<Sample> samples = new ArrayList<Sample>();
    }

    static final class Track {
        byte[] trak;
        byte[] trex;
        long timescale = 1000;
        long duration;
        final List<Fragment> fragments = new ArrayList<Fragment>();
    }

    static final class Source {
        byte[] ftyp;
        byte[] moov;
        final Track track = new Track();
        File file;
    }

    // ------------------------------------------------------------------ reading

    private static Source read(File file) throws IOException {
        Source source = new Source();
        source.file = file;
        RandomAccessFile raf = new RandomAccessFile(file, "r");
        try {
            long length = raf.length();
            long pos = 0;
            while (pos + 8 <= length) {
                raf.seek(pos);
                byte[] head = new byte[8];
                raf.readFully(head);
                long size = u32(head, 0);
                String type = new String(head, 4, 4, "ISO-8859-1");
                int header = 8;
                if (size == 1) {
                    byte[] ext = new byte[8];
                    raf.readFully(ext);
                    size = u64(ext, 0);
                    header = 16;
                } else if (size == 0) {
                    size = length - pos;
                }
                if (size < header) {
                    break;
                }
                if (type.equals("ftyp")) {
                    source.ftyp = range(raf, pos, (int) size);
                } else if (type.equals("moov")) {
                    source.moov = range(raf, pos, (int) size);
                    readMoov(source);
                } else if (type.equals("moof")) {
                    byte[] moof = range(raf, pos, (int) size);
                    long fallback = dataAfter(raf, pos + size, length);
                    readMoof(source.track, moof, pos, fallback);
                }
                pos += size;
            }
        } finally {
            raf.close();
        }
        for (Fragment fragment : source.track.fragments) {
            for (Sample sample : fragment.samples) {
                source.track.duration += sample.duration;
            }
        }
        return source;
    }

    /** The first byte of the mdat that follows a moof, used when a trun has no offset. */
    private static long dataAfter(RandomAccessFile raf, long pos, long length) throws IOException {
        if (pos + 8 > length) {
            return pos;
        }
        raf.seek(pos);
        byte[] head = new byte[8];
        raf.readFully(head);
        long size = u32(head, 0);
        String type = new String(head, 4, 4, "ISO-8859-1");
        if (!type.equals("mdat")) {
            return pos;
        }
        return size == 1 ? pos + 16 : pos + 8;
    }

    private static void readMoov(Source source) throws IOException {
        byte[] moov = source.moov;
        List<Box> kids = boxes(moov, 8, moov.length);
        Box trak = find(kids, "trak");
        if (trak == null) {
            throw new IOException("No video or audio track in the stream");
        }
        source.track.trak = trak.bytes(moov);
        Box mdhd = find(boxes(trak.payload, 0, trak.payload.length), "mdia");
        if (mdhd != null) {
            Box media = find(boxes(mdhd.payload, 0, mdhd.payload.length), "mdhd");
            if (media != null) {
                source.track.timescale = media.timescale();
            }
        }
        Box mvex = find(kids, "mvex");
        if (mvex != null) {
            Box trex = find(boxes(mvex.payload, 0, mvex.payload.length), "trex");
            if (trex != null) {
                source.track.trex = trex.raw(mvex.payload);
            }
        }
    }

    private static void readMoof(Track track, byte[] moof, long moofStart, long fallback)
            throws IOException {
        List<Box> kids = boxes(moof, 8, moof.length);
        for (Box box : kids) {
            if (!box.type.equals("traf")) {
                continue;
            }
            List<Box> parts = boxes(box.payload, 0, box.payload.length);
            Box tfhdBox = find(parts, "tfhd");
            if (tfhdBox == null) {
                continue;
            }
            byte[] tfhd = tfhdBox.payload;
            int tfFlags = (int) u32(tfhd, 0) & 0xFFFFFF;
            int pos = 8;
            long baseData = -1;
            if ((tfFlags & 0x000001) != 0) {
                baseData = u64(tfhd, pos);
                pos += 8;
            }
            if ((tfFlags & 0x000002) != 0) {
                pos += 4;
            }
            int defDuration = 0;
            int defSize = 0;
            int defFlags = 0;
            if ((tfFlags & 0x000008) != 0) {
                defDuration = (int) u32(tfhd, pos);
                pos += 4;
            }
            if ((tfFlags & 0x000010) != 0) {
                defSize = (int) u32(tfhd, pos);
                pos += 4;
            }
            if ((tfFlags & 0x000020) != 0) {
                defFlags = (int) u32(tfhd, pos);
                pos += 4;
            }
            boolean moofBase = (tfFlags & 0x020000) != 0;
            long base = moofBase ? moofStart : (baseData >= 0 ? baseData : fallback);
            Box tfdtBox = find(parts, "tfdt");
            long time = 0;
            if (tfdtBox != null) {
                byte[] tfdt = tfdtBox.payload;
                int version = tfdt[0] & 0xFF;
                time = version == 1 ? u64(tfdt, 4) : u32(tfdt, 4);
            }
            long running = time;
            for (Box part : parts) {
                if (!part.type.equals("trun")) {
                    continue;
                }
                byte[] trun = part.payload;
                int trFlags = (int) u32(trun, 0) & 0xFFFFFF;
                int count = (int) u32(trun, 4);
                int index = 8;
                if ((trFlags & 0x000001) != 0) {
                    index += 4;
                }
                if ((trFlags & 0x000004) != 0) {
                    index += 4;
                }
                Fragment fragment = new Fragment();
                fragment.base = running;
                long dataOffset = (trFlags & 0x000001) != 0 ? (int) u32(trun, 8) : 0;
                fragment.dataStart = base + dataOffset;
                for (int i = 0; i < count; i++) {
                    Sample sample = new Sample();
                    sample.duration = (trFlags & 0x000100) != 0 ? (int) u32(trun, index) : defDuration;
                    if ((trFlags & 0x000100) != 0) {
                        index += 4;
                    }
                    sample.size = (trFlags & 0x000200) != 0 ? (int) u32(trun, index) : defSize;
                    if ((trFlags & 0x000200) != 0) {
                        index += 4;
                    }
                    sample.flags = (trFlags & 0x000400) != 0 ? (int) u32(trun, index) : defFlags;
                    if ((trFlags & 0x000400) != 0) {
                        index += 4;
                    }
                    sample.cto = (trFlags & 0x000800) != 0 ? (int) u32(trun, index) : 0;
                    if ((trFlags & 0x000800) != 0) {
                        index += 4;
                    }
                    fragment.samples.add(sample);
                    fragment.bytes += sample.size;
                    running += sample.duration;
                }
                track.fragments.add(fragment);
            }
        }
    }

    // ------------------------------------------------------------------ writing

    static void mux(File videoFile, File audioFile, File outFile) throws IOException {
        Source video = read(videoFile);
        Source audio = read(audioFile);
        byte[] ftyp = video.ftyp != null ? video.ftyp : audio.ftyp;
        if (ftyp == null) {
            throw new IOException("The stream has no file header");
        }
        byte[] moovVideo = video.moov;
        byte[] moovAudio = audio.moov;
        if (moovVideo == null || moovAudio == null) {
            throw new IOException("The stream has no moov box");
        }
        List<Box> vKids = boxes(moovVideo, 8, moovVideo.length);
        List<Box> aKids = boxes(moovAudio, 8, moovAudio.length);
        Box mvhdBox = find(vKids, "mvhd");
        long movieTimescale = mvhdBox != null ? mvhdBox.timescale() : 1000;
        byte[] mvhdBytes = mvhdBox != null ? patchMvhd(mvhdBox.payload, movieTimescale,
                bytesToTime(video.track, movieTimescale), bytesToTime(audio.track, movieTimescale))
                : mvhd(1000, 0);
        byte[] trakVideo = patchTrak(video.track.trak, 1, movieTimescale,
                video.track.duration, video.track.timescale);
        byte[] trakAudio = patchTrak(audio.track.trak, 2, movieTimescale,
                audio.track.duration, audio.track.timescale);
        byte[] trexVideo = patchTrex(video.track.trex, 1);
        byte[] trexAudio = patchTrex(audio.track.trex, 2);
        List<byte[]> mvexKids = new ArrayList<byte[]>();
        if (trexVideo != null) {
            mvexKids.add(trexVideo);
        }
        if (trexAudio != null) {
            mvexKids.add(trexAudio);
        }
        byte[] moov = box("moov", mvhdBytes, trakVideo, trakAudio, box("mvex", mvexKids));

        RandomAccessFile vIn = new RandomAccessFile(videoFile, "r");
        RandomAccessFile aIn = new RandomAccessFile(audioFile, "r");
        OutputStream out = new FileOutputStream(outFile);
        try {
            out.write(ftyp);
            out.write(moov);
            byte[] buffer = new byte[262144];
            int sequence = 1;
            int vi = 0;
            int ai = 0;
            List<Fragment> videoFrags = video.track.fragments;
            List<Fragment> audioFrags = audio.track.fragments;
            while (vi < videoFrags.size() || ai < audioFrags.size()) {
                Fragment vf = vi < videoFrags.size() ? videoFrags.get(vi) : null;
                List<Fragment> group = new ArrayList<Fragment>();
                if (vf != null) {
                    long end = vf.base;
                    for (Sample sample : vf.samples) {
                        end += sample.duration;
                    }
                    while (ai < audioFrags.size() && audioFrags.get(ai).base < end) {
                        group.add(audioFrags.get(ai));
                        ai++;
                    }
                    vi++;
                } else {
                    group.add(audioFrags.get(ai));
                    ai++;
                }
                writeFragment(out, sequence++, vf, group, vIn, aIn, buffer);
            }
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
            vIn.close();
            aIn.close();
        }
    }

    private static void writeFragment(OutputStream out, int sequence, Fragment video,
            List<Fragment> audio, RandomAccessFile vIn, RandomAccessFile aIn, byte[] buffer)
            throws IOException {
        List<Sample> audioSamples = new ArrayList<Sample>();
        long audioBase = 0;
        for (int i = 0; i < audio.size(); i++) {
            Fragment fragment = audio.get(i);
            if (i == 0) {
                audioBase = fragment.base;
            }
            audioSamples.addAll(fragment.samples);
        }
        byte[] mfhd = mfhd(sequence);
        byte[] trafVideo = video == null ? null : traf(1, video.base, video.samples, 0);
        byte[] trafAudio = audioSamples.isEmpty() ? null : traf(2, audioBase, audioSamples, 0);
        int moofSize = 8 + mfhd.length + (trafVideo == null ? 0 : trafVideo.length)
                + (trafAudio == null ? 0 : trafAudio.length);
        long videoBytes = video == null ? 0 : video.bytes;
        int videoOffset = moofSize + 8;
        int audioOffset = (int) (videoOffset + videoBytes);
        if (trafVideo != null) {
            trafVideo = traf(1, video.base, video.samples, videoOffset);
        }
        if (trafAudio != null) {
            trafAudio = traf(2, audioBase, audioSamples, audioOffset);
        }
        List<byte[]> parts = new ArrayList<byte[]>();
        parts.add(mfhd);
        if (trafVideo != null) {
            parts.add(trafVideo);
        }
        if (trafAudio != null) {
            parts.add(trafAudio);
        }
        out.write(box("moof", parts));
        long total = videoBytes;
        for (Fragment fragment : audio) {
            total += fragment.bytes;
        }
        out.write(mdatHeader(8 + total));
        if (video != null) {
            copy(vIn, video, out, buffer);
        }
        for (Fragment fragment : audio) {
            copy(aIn, fragment, out, buffer);
        }
    }

    private static void copy(RandomAccessFile in, Fragment fragment, OutputStream out,
            byte[] buffer) throws IOException {
        in.seek(fragment.dataStart);
        long left = fragment.bytes;
        while (left > 0) {
            int want = (int) Math.min(buffer.length, left);
            int read = in.read(buffer, 0, want);
            if (read <= 0) {
                throw new IOException("The stream ended early");
            }
            out.write(buffer, 0, read);
            left -= read;
        }
    }

    // --------------------------------------------------------------------- boxes

    static final class Box {
        String type;
        byte[] payload;
        int start;
        int end;
        byte[] source;

        byte[] raw(byte[] parent) {
            return Arrays.copyOfRange(parent, start, end);
        }

        byte[] bytes(byte[] parent) {
            return raw(parent);
        }

        long timescale() {
            int version = payload[0] & 0xFF;
            return version == 1 ? u32(payload, 20) : u32(payload, 12);
        }
    }

    private static List<Box> boxes(byte[] data, int offset, int end) {
        List<Box> list = new ArrayList<Box>();
        int pos = offset;
        while (pos + 8 <= end) {
            long size = u32(data, pos);
            int header = 8;
            if (size == 1) {
                if (pos + 16 > end) {
                    break;
                }
                size = u64(data, pos + 8);
                header = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < header || pos + size > end) {
                break;
            }
            Box box = new Box();
            box.type = new String(data, pos + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            box.start = pos;
            box.end = (int) (pos + size);
            box.source = data;
            box.payload = Arrays.copyOfRange(data, pos + header, (int) (pos + size));
            list.add(box);
            pos += size;
        }
        return list;
    }

    private static Box find(List<Box> list, String type) {
        for (Box box : list) {
            if (box.type.equals(type)) {
                return box;
            }
        }
        return null;
    }

    private static byte[] box(String type, byte[]... parts) {
        return box(type, Arrays.asList(parts));
    }

    private static byte[] box(String type, List<byte[]> parts) {
        int size = 8;
        for (byte[] part : parts) {
            size += part == null ? 0 : part.length;
        }
        byte[] out = new byte[size];
        put32(out, 0, size);
        putType(out, 4, type);
        int pos = 8;
        for (byte[] part : parts) {
            if (part == null) {
                continue;
            }
            System.arraycopy(part, 0, out, pos, part.length);
            pos += part.length;
        }
        return out;
    }

    private static byte[] mfhd(int sequence) {
        byte[] payload = new byte[8];
        put32(payload, 4, sequence);
        return box("mfhd", payload);
    }

    private static byte[] mdatHeader(long size) {
        byte[] out = new byte[8];
        put32(out, 0, size);
        putType(out, 4, "mdat");
        return out;
    }

    private static byte[] traf(int trackId, long baseTime, List<Sample> samples,
            int dataOffset) {
        byte[] tfhd = new byte[12];
        put32(tfhd, 0, 0x020000);
        put32(tfhd, 4, trackId);
        put32(tfhd, 8, 0);
        byte[] tfdt = new byte[12];
        tfdt[0] = 1;
        put64(tfdt, 4, baseTime);
        int count = samples.size();
        int size = 12 + count * 16;
        byte[] trun = new byte[size];
        put32(trun, 0, 0x000F01);
        put32(trun, 4, count);
        put32(trun, 8, dataOffset);
        int pos = 12;
        for (Sample sample : samples) {
            put32(trun, pos, sample.duration);
            put32(trun, pos + 4, sample.size);
            put32(trun, pos + 8, sample.flags);
            put32(trun, pos + 12, sample.cto);
            pos += 16;
        }
        // tfhd is 16 bytes with a default-base-is-moof flag and no defaults, so the
        // trun carries every field the decoder needs.
        byte[] tfhdRaw = box("tfhd", Arrays.copyOf(tfhd, 8));
        return box("traf", tfhdRaw, box("tfdt", tfdt), box("trun", trun));
    }

    // ------------------------------------------------------------------- patching

    private static byte[] patchTrex(byte[] trex, int trackId) {
        if (trex == null) {
            return null;
        }
        byte[] out = trex.clone();
        put32(out, 12, trackId);
        return out;
    }

    private static byte[] patchTrak(byte[] trak, int trackId, long movieTimescale,
            long duration, long timescale) {
        byte[] copy = trak.clone();
        List<Box> kids = boxes(copy, 8, copy.length);
        Box tkhd = find(kids, "tkhd");
        if (tkhd != null) {
            byte[] payload = tkhd.payload;
            int version = payload[0] & 0xFF;
            long inMovie = timescale > 0 ? duration * movieTimescale / timescale : 0;
            if (version == 1) {
                put32(payload, 20, trackId);
                put64(payload, 28, inMovie);
            } else {
                put32(payload, 12, trackId);
                put32(payload, 20, inMovie);
            }
            int start = tkhd.start + 8;
            System.arraycopy(payload, 0, copy, start, payload.length);
        }
        return copy;
    }

    private static byte[] patchMvhd(byte[] payload, long timescale, long videoDuration,
            long audioDuration) {
        byte[] out = payload.clone();
        int version = out[0] & 0xFF;
        long duration = Math.max(videoDuration, audioDuration);
        if (version == 1) {
            put32(out, 20, timescale);
            put64(out, 24, duration);
            put32(out, 108, 3);
        } else {
            put32(out, 12, timescale);
            put32(out, 16, duration);
            put32(out, 96, 3);
        }
        return box("mvhd", out);
    }

    private static byte[] mvhd(long timescale, long duration) {
        byte[] payload = new byte[100];
        put32(payload, 12, timescale);
        put32(payload, 16, duration);
        put32(payload, 20, 0x00010000);
        put32(payload, 96, 3);
        return box("mvhd", payload);
    }

    private static long bytesToTime(Track track, long movieTimescale) {
        if (track.timescale <= 0) {
            return 0;
        }
        return track.duration * movieTimescale / track.timescale;
    }

    // -------------------------------------------------------------------- numbers

    private static byte[] range(RandomAccessFile raf, long start, int length) throws IOException {
        byte[] out = new byte[length];
        raf.seek(start);
        raf.readFully(out);
        return out;
    }

    private static long u32(byte[] data, int at) {
        return ((data[at] & 0xFFL) << 24) | ((data[at + 1] & 0xFFL) << 16)
                | ((data[at + 2] & 0xFFL) << 8) | (data[at + 3] & 0xFFL);
    }

    private static long u64(byte[] data, int at) {
        return (u32(data, at) << 32) | u32(data, at + 4);
    }

    private static void put32(byte[] data, int at, long value) {
        data[at] = (byte) (value >>> 24);
        data[at + 1] = (byte) (value >>> 16);
        data[at + 2] = (byte) (value >>> 8);
        data[at + 3] = (byte) value;
    }

    private static void put64(byte[] data, int at, long value) {
        put32(data, at, value >>> 32);
        put32(data, at + 4, value);
    }

    private static void putType(byte[] data, int at, String type) {
        for (int i = 0; i < 4; i++) {
            data[at + i] = (byte) type.charAt(i);
        }
    }
}
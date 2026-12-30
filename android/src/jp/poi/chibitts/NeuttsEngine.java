package jp.poi.chibitts;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class NeuttsEngine {
    private static final String TAG = "ChibiTtsService";
    public static final String KEY_DEFAULT_EN = "default_voice_neutts_en";
    public static final String KEY_DEFAULT_ZH = "default_voice_neutts_zh";
    public static final String KEY_ENABLE_NEUTTS = "enable_neutts_engine";
    public static final String VOICE_PREFIX_EN = "en-us-neutts-";
    public static final String VOICE_PREFIX_ZH = "zh-cn-neutts-";
    private static final String ASSET_STAMP = "1";
    private static final String BACKBONE = "neutts-backbone-q8_0.gguf";
    private static final String DECODER = "neutts-decoder-q8_0.gguf";
    private static final long BACKBONE_SIZE = 54083840L;
    private static final long DECODER_SIZE = 24452704L;
    private static final String BACKBONE_SHA = "03385d49ed39ff33cb560cb996b4d687c2bd504d9f9cc4bc1e829ee6deb7c119";
    private static final String DECODER_SHA = "3d08dd4dc9ba827b15aa14dc6e3f84bf5fee78d72f4e70ceb204090025bdc72d";
    public static final String MODEL_RELEASE_BASE = "https://github.com/noame19/chibi-tts-android/releases/download/models-v1/";
    private static final String CUSTOM_VOICES_FILE = "custom_voices.tsv";

    public interface ProgressListener {
        void onProgress(String stage, long done, long total);
    }

    public static final class VoiceEntry {
        public final String voiceName;
        public final String shortName;
        public final String language;
        public final Locale locale;
        public final String transcript;

        VoiceEntry(String voiceName, String shortName, String language, Locale locale, String transcript) {
            this.voiceName = voiceName;
            this.shortName = shortName;
            this.language = language;
            this.locale = locale;
            this.transcript = transcript;
        }
    }

    private static final VoiceEntry[] VOICES = new VoiceEntry[] {
        new VoiceEntry(VOICE_PREFIX_EN + "arthur", "arthur", "en", Locale.US, "People look, but no one ever finds it."),
        new VoiceEntry(VOICE_PREFIX_EN + "nora", "nora", "en", Locale.US, "The cell is the basic unit of all living things, and all organisms are"),
        new VoiceEntry(VOICE_PREFIX_EN + "amelia", "amelia", "en", Locale.US, "It is part of the National Underground Railroad Network"),
        new VoiceEntry(VOICE_PREFIX_EN + "oscar", "oscar", "en", Locale.US, "Bitcoin mining can be done with graphics cards"),
        new VoiceEntry(VOICE_PREFIX_ZH + "wei", "wei", "zh", Locale.CHINA, "原子如此微小,以至于这句话末尾的句号处可以"),
        new VoiceEntry(VOICE_PREFIX_ZH + "lin", "lin", "zh", Locale.CHINA, "征服菲律宾时的战争开支是由菲律宾人民自己"),
        new VoiceEntry(VOICE_PREFIX_ZH + "jun", "jun", "zh", Locale.CHINA, "这些夫妇可能会为他们的孩子制定收养计划。"),
        new VoiceEntry(VOICE_PREFIX_ZH + "mei", "mei", "zh", Locale.CHINA, "薄墙不可能长时间抵抗得住一次坚决的"),
        new VoiceEntry(VOICE_PREFIX_ZH + "hao", "hao", "zh", Locale.CHINA, "土耳其三面环海：西面是爱琴海，北面是黑海")
    };

    public static int builtinVoiceCount() {
        return VOICES.length;
    }

    private boolean loaded = false;
    private String currentVoiceKey = null;

    private static VoiceEntry customEntry(Context ctx, String shortName, String lang, String transcript) {
        String l = normalizeLang(lang);
        if (!"en".equals(l) && !"zh".equals(l)) return null;
        String prefix = "en".equals(l) ? VOICE_PREFIX_EN : VOICE_PREFIX_ZH;
        Locale locale = "en".equals(l) ? Locale.US : Locale.CHINA;
        return new VoiceEntry(prefix + shortName, shortName, l, locale, transcript == null ? "" : transcript);
    }

    public static List<VoiceEntry> allVoiceEntries(Context ctx) {
        List<VoiceEntry> out = new ArrayList<>();
        Collections.addAll(out, VOICES);
        File f = new File(voiceDir(ctx), CUSTOM_VOICES_FILE);
        if (f.isFile()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String[] parts = line.split("\t", 3);
                    if (parts.length < 3) continue;
                    VoiceEntry e = customEntry(ctx, parts[0], parts[1], parts[2]);
                    if (e != null) out.add(e);
                }
            } catch (IOException ignored) {
            }
        }
        return out;
    }

    public static List<Voice> voices(Context ctx) {
        List<Voice> out = new ArrayList<>();
        for (VoiceEntry e : allVoiceEntries(ctx)) {
            out.add(new Voice(
                e.voiceName,
                e.locale,
                Voice.QUALITY_HIGH,
                Voice.LATENCY_NORMAL,
                false,
                Collections.emptySet()
            ));
        }
        return out;
    }

    public static boolean isVoiceName(Context ctx, String name) {
        return findVoice(ctx, name) != null;
    }

    public static VoiceEntry findVoice(String name) {
        if (name == null || name.isEmpty()) return null;
        for (VoiceEntry e : VOICES) {
            if (e.voiceName.equals(name) || e.shortName.equals(name)) return e;
        }
        return null;
    }

    public static VoiceEntry findVoice(Context ctx, String name) {
        if (name == null || name.isEmpty()) return null;
        for (VoiceEntry e : allVoiceEntries(ctx)) {
            if (e.voiceName.equals(name) || e.shortName.equals(name)) return e;
        }
        return null;
    }

    public static String defaultVoiceName(Context ctx, String lang, SharedPreferences prefs) {
        String l = normalizeLang(lang);
        if ("en".equals(l)) {
            String shortName = prefs.getString(KEY_DEFAULT_EN, "arthur");
            VoiceEntry e = findVoice(ctx, shortName);
            return (e != null && "en".equals(e.language)) ? e.voiceName : VOICE_PREFIX_EN + "arthur";
        }
        if ("zh".equals(l)) {
            String shortName = prefs.getString(KEY_DEFAULT_ZH, "wei");
            VoiceEntry e = findVoice(ctx, shortName);
            return (e != null && "zh".equals(e.language)) ? e.voiceName : VOICE_PREFIX_ZH + "wei";
        }
        return null;
    }

    public static String normalizeLang(String lang) {
        if (lang == null) return "";
        String l = lang.toLowerCase(Locale.ROOT);
        if (l.equals("ja") || l.equals("jpn")) return "ja";
        if (l.equals("zh") || l.equals("zho") || l.equals("chi")) return "zh";
        if (l.equals("en") || l.equals("eng")) return "en";
        return l;
    }

    public static boolean isEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_ENABLE_NEUTTS, true);
    }

    private static File baseDir(Context ctx) {
        File f = new File(ctx.getFilesDir(), "neutts");
        f.mkdirs();
        return f;
    }

    private static File dataDir(Context ctx) {
        return new File(ctx.getFilesDir(), "neutts-data");
    }

    private static File voiceDir(Context ctx) {
        File f = new File(baseDir(ctx), "voices");
        f.mkdirs();
        return f;
    }

    private static File findModel(Context ctx, String name, long expectedSize) {
        File local = new File(baseDir(ctx), name);
        if (local.isFile() && local.length() == expectedSize) return local;
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            File external = new File(new File(ext, "neutts"), name);
            if (external.isFile() && external.length() == expectedSize) return external;
        }
        return null;
    }

    public static boolean isModelPresent(Context ctx) {
        return findModel(ctx, BACKBONE, BACKBONE_SIZE) != null && findModel(ctx, DECODER, DECODER_SIZE) != null;
    }

    public static String missingReason(Context ctx) {
        File b = new File(baseDir(ctx), BACKBONE);
        File d = new File(baseDir(ctx), DECODER);
        if (findModel(ctx, BACKBONE, BACKBONE_SIZE) == null) {
            return ctx.getString(b.isFile() && b.length() > 0 ? R.string.neutts_model_damaged : R.string.neutts_model_missing, BACKBONE);
        }
        if (findModel(ctx, DECODER, DECODER_SIZE) == null) {
            return ctx.getString(d.isFile() && d.length() > 0 ? R.string.neutts_model_damaged : R.string.neutts_model_missing, DECODER);
        }
        return "";
    }

    private static String sha256(File f) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static void downloadOne(String name, long expectedSize, String expectedSha, File dst, String stage, ProgressListener listener) throws IOException {
        if (dst.isFile() && dst.length() == expectedSize && expectedSha.equals(sha256(dst))) return;
        File tmp = new File(dst.getAbsolutePath() + ".tmp");
        if (tmp.isFile() && tmp.length() > expectedSize) tmp.delete();
        long existing = tmp.isFile() ? tmp.length() : 0L;
        HttpURLConnection conn = (HttpURLConnection) new URL(MODEL_RELEASE_BASE + name).openConnection();
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(60000);
        conn.setRequestProperty("User-Agent", "tiny-tts-android");
        if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
        conn.connect();
        int code = conn.getResponseCode();
        if (code != 200 && code != 206) {
            conn.disconnect();
            throw new IOException("HTTP " + code + " for " + name);
        }
        if (code == 200) existing = 0L;
        long done = existing;
        try (InputStream in = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(tmp, existing > 0)) {
            byte[] buf = new byte[65536];
            int n;
            long last = 0L;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                done += n;
                if (listener != null && done - last >= 262144L) {
                    last = done;
                    listener.onProgress(stage, done, expectedSize);
                }
            }
        } finally {
            conn.disconnect();
        }
        if (tmp.length() != expectedSize) {
            throw new IOException("size mismatch for " + name + ": got " + tmp.length() + " want " + expectedSize);
        }
        String got = sha256(tmp);
        if (!expectedSha.equals(got)) {
            tmp.delete();
            throw new IOException("sha256 mismatch for " + name + ": got " + got);
        }
        if (dst.exists() && !dst.delete()) {
            throw new IOException("cannot replace " + dst);
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException("cannot move " + tmp);
        }
    }

    public static void downloadModels(Context ctx, ProgressListener listener) throws IOException {
        File dir = baseDir(ctx);
        downloadOne(BACKBONE, BACKBONE_SIZE, BACKBONE_SHA, new File(dir, BACKBONE), "backbone", listener);
        downloadOne(DECODER, DECODER_SIZE, DECODER_SHA, new File(dir, DECODER), "decoder", listener);
    }

    public static VoiceEntry importMtv(Context ctx, InputStream in, String fileName, String transcript, String lang) throws IOException {
        String l = normalizeLang(lang);
        if (!"en".equals(l) && !"zh".equals(l)) throw new IOException(ctx.getString(R.string.neutts_import_err_language, lang));
        if (transcript == null || transcript.trim().isEmpty()) throw new IOException(ctx.getString(R.string.neutts_import_err_transcript));
        String base = fileName == null ? "custom" : fileName;
        if (base.toLowerCase(Locale.ROOT).endsWith(".mtv")) base = base.substring(0, base.length() - 4);
        StringBuilder slug = new StringBuilder();
        for (int i = 0; i < base.length(); i++) {
            char c = Character.toLowerCase(base.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-') slug.append(c);
            else slug.append('-');
        }
        String shortName = "custom-" + slug.toString().replaceAll("-+", "-").replaceAll("^-|-$", "");
        if (shortName.equals("custom-")) shortName = "custom-voice";
        File voices = voiceDir(ctx);
        File dst = new File(voices, shortName + ".mtv");
        File tmp = new File(voices, shortName + ".mtv.tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new IOException(ctx.getString(R.string.neutts_import_err_save));
        }
        File meta = new File(voices, CUSTOM_VOICES_FILE);
        StringBuilder content = new StringBuilder();
        if (meta.isFile()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(meta), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith(shortName + "\t")) continue;
                    content.append(line).append('\n');
                }
            }
        }
        content.append(shortName).append('\t').append(l).append('\t').append(transcript.replace('\t', ' ').replace('\n', ' ')).append('\n');
        try (FileOutputStream fos = new FileOutputStream(meta)) {
            fos.write(content.toString().getBytes("UTF-8"));
        }
        return customEntry(ctx, shortName, l, transcript);
    }

    private static void copyAssetTree(AssetManager am, String assetPath, File out) throws IOException {
        String[] children = am.list(assetPath);
        if (children != null && children.length > 0) {
            if (!out.isDirectory() && !out.mkdirs()) {
                throw new IOException("mkdir " + out);
            }
            for (String child : children) {
                copyAssetTree(am, assetPath + "/" + child, new File(out, child));
            }
            return;
        }
        File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("mkdir " + parent);
        }
        try (InputStream in = am.open(assetPath); FileOutputStream fos = new FileOutputStream(out)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
        }
    }

    private static void ensureAssets(Context ctx) throws IOException {
        File stamp = new File(baseDir(ctx), ".assets-" + ASSET_STAMP);
        if (stamp.isFile()) return;
        AssetManager am = ctx.getAssets();
        copyAssetTree(am, "neutts-data", dataDir(ctx));
        File voices = voiceDir(ctx);
        for (VoiceEntry e : VOICES) {
            File out = new File(voices, e.shortName + ".mtv");
            try (InputStream in = am.open("neutts/voices/" + e.shortName + ".mtv");
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                }
            }
        }
        try (FileOutputStream fos = new FileOutputStream(stamp)) {
            fos.write(ASSET_STAMP.getBytes("UTF-8"));
        }
    }

    public synchronized boolean load(Context ctx, SharedPreferences prefs) {
        if (loaded) return true;
        if (!isModelPresent(ctx)) {
            Log.w(TAG, "neutts load skipped: " + missingReason(ctx));
            return false;
        }
        try {
            ensureAssets(ctx);
        } catch (IOException e) {
            Log.e(TAG, "neutts asset extract failed", e);
            return false;
        }
        File backbone = findModel(ctx, BACKBONE, BACKBONE_SIZE);
        File decoder = findModel(ctx, DECODER, DECODER_SIZE);
        if (backbone == null || decoder == null) return false;
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        long t0 = System.nanoTime();
        int rc = NeuttsTts.nativeLoad(backbone.getAbsolutePath(), decoder.getAbsolutePath(), dataDir(ctx).getAbsolutePath(), threads);
        if (rc != 0) {
            Log.e(TAG, "neutts nativeLoad failed: rc=" + rc + " err=" + NeuttsTts.nativeLastError());
            return false;
        }
        loaded = true;
        currentVoiceKey = null;
        prefs.edit()
            .putBoolean(ChibiTtsService.KEY_STATUS_NEUTTS_LOADED, true)
            .putLong(ChibiTtsService.KEY_STATUS_UPDATED, System.currentTimeMillis())
            .apply();
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        Log.i(TAG, "Initialized neutts: load=" + ms + "ms threads=" + threads);
        return true;
    }

    public synchronized void release(String reason) {
        if (!loaded && currentVoiceKey == null) {
            NeuttsTts.nativeRelease();
            return;
        }
        NeuttsTts.nativeCancel();
        NeuttsTts.nativeRelease();
        loaded = false;
        currentVoiceKey = null;
        Log.i(TAG, "Released neutts: reason=" + reason);
    }

    public synchronized boolean isLoaded() {
        return loaded;
    }

    private VoiceEntry resolveVoice(Context ctx, String requestedVoice, String lang, SharedPreferences prefs) {
        String l = normalizeLang(lang);
        VoiceEntry e = findVoice(ctx, requestedVoice);
        if (e != null && l.equals(e.language)) return e;
        String def = defaultVoiceName(ctx, l, prefs);
        e = findVoice(ctx, def);
        if (e != null) return e;
        for (VoiceEntry v : allVoiceEntries(ctx)) {
            if (l.equals(v.language)) return v;
        }
        return null;
    }

    private synchronized boolean ensureVoice(Context ctx, VoiceEntry e) {
        String key = e.shortName + "|" + e.language;
        if (key.equals(currentVoiceKey)) return true;
        File voiceFile = new File(voiceDir(ctx), e.shortName + ".mtv");
        int rc = NeuttsTts.nativeOpenVoice(voiceFile.getAbsolutePath(), e.transcript, e.language);
        if (rc != 0) {
            Log.e(TAG, "neutts voice open failed: rc=" + rc + " voice=" + e.shortName
                + " err=" + NeuttsTts.nativeLastError());
            currentVoiceKey = null;
            return false;
        }
        currentVoiceKey = key;
        Log.i(TAG, "neutts voice opened: " + e.voiceName);
        return true;
    }

    public int synthesize(
        Context ctx,
        SharedPreferences prefs,
        String text,
        String requestedVoice,
        String lang,
        float speed,
        float pitch,
        SynthesisCallback callback
    ) {
        if (!load(ctx, prefs)) {
            callback.error();
            return -1;
        }
        VoiceEntry e = resolveVoice(ctx, requestedVoice, lang, prefs);
        if (e == null || !ensureVoice(ctx, e)) {
            callback.error();
            return -2;
        }
        int sampleRate = NeuttsTts.nativeSampleRate();
        if (text == null || text.trim().isEmpty()) {
            if (callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1) == TextToSpeech.SUCCESS) {
                callback.done();
                return 0;
            }
            callback.error();
            return -3;
        }
        if (callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) {
            return -4;
        }
        final int maxBuf = Math.max(4096, callback.getMaxBufferSize());
        final long startNs = System.nanoTime();
        final long[] firstChunkMs = new long[] { -1L };
        final long[] stats = new long[] { 0L, 0L, 0L };
        int rc = NeuttsTts.nativeSynthesize(
            text,
            e.language,
            42L,
            speed,
            pitch,
            pcm -> {
                if (firstChunkMs[0] < 0) {
                    firstChunkMs[0] = (System.nanoTime() - startNs) / 1_000_000L;
                }
                for (int i = 0; i + 1 < pcm.length; i += 2) {
                    int lo = pcm[i] & 0xff;
                    int hi = pcm[i + 1];
                    int s = (short)((hi << 8) | lo);
                    int a = Math.abs(s);
                    if (a > stats[1]) stats[1] = a;
                    stats[2] += (long) s * s;
                    stats[0]++;
                }
                int offset = 0;
                while (offset < pcm.length) {
                    int len = Math.min(maxBuf, pcm.length - offset);
                    if (callback.audioAvailable(pcm, offset, len) != TextToSpeech.SUCCESS) {
                        NeuttsTts.nativeCancel();
                        return;
                    }
                    offset += len;
                }
            }
        );
        long totalMs = (System.nanoTime() - startNs) / 1_000_000L;
        if (rc < 0) {
            Log.w(TAG, "neutts synth failed: rc=" + rc + " voice=" + e.voiceName
                + " lang=" + e.language + " len=" + text.length() + " err=" + NeuttsTts.nativeLastError());
            callback.error();
            return rc;
        }
        double rms = stats[0] > 0 ? Math.sqrt(stats[2] / (double) stats[0]) : 0.0;
        long durationMs = stats[0] * 1000L / Math.max(1, sampleRate);
        Log.i(TAG, "neutts synth voice=" + e.voiceName + " lang=" + e.language
            + " speed=" + speed + " pitch=" + pitch
            + " len=" + text.length() + " ttfa=" + firstChunkMs[0] + "ms total=" + totalMs + "ms rc=" + rc
            + " sr=" + sampleRate + " samples=" + stats[0] + " duration=" + durationMs + "ms"
            + " peak=" + stats[1] + " rms=" + String.format(Locale.US, "%.1f", rms));
        callback.done();
        return rc;
    }
}

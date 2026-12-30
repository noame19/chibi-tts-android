package jp.poi.chibitts;

public final class NeuttsTts {
    static {
        System.loadLibrary("neutts_jni");
    }

    public interface AudioCallback {
        void onAudioChunk(byte[] pcm16le);
    }

    public static native int nativeLoad(String backbone, String decoder, String dataDir, int threads);
    public static native String nativeLastError();
    public static native int nativeOpenVoice(String voicePath, String transcript, String language);
    public static native int nativeSynthesize(
        String text,
        String language,
        long seed,
        float speed,
        float pitch,
        AudioCallback callback
    );
    public static native void nativeCancel();
    public static native void nativeRelease();
    public static native int nativeSampleRate();
}

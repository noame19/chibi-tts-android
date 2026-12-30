package jp.poi.chibitts;

import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@SuppressWarnings("deprecation")
public class SettingsActivity extends Activity {
    private static final int REQ_OPEN_DICT = 1001;
    private static final int REQ_OPEN_MODEL = 1002;
    private static final int REQ_OPEN_MTV = 1003;
    private static final String KEY_TEST_TEXT = "last_test_text";

    private static final float[] PITCH_RANGE_VALUES = { 0.7f, 0.85f, 1.0f, 1.15f, 1.3f };
    private static final int[] SENTENCE_PAUSE_VALUES = { 80, 120, 167, 250, 350 };
    private static final int[] COMMA_PAUSE_VALUES = { 0, 30, 50, 80, 120 };
    private static final float[] GAIN_VALUES = { 0.8f, 1.0f, 1.25f, 1.5f, 1.8f };
    private static final String[] READER_VALUES = {
        ChibiTtsService.READER_LEXIBIT,
        ChibiTtsService.READER_CHIBI
    };
    private static final String[] MODE_VALUES = {
        ChibiTtsService.MODE_1T,
        ChibiTtsService.MODE_4T,
        ChibiTtsService.MODE_4T_COMMA
    };

    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private volatile long speakStartNs = 0L;
    private volatile String lastStatus;
    private volatile boolean modelDownloading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState == null) {
            getFragmentManager()
                .beginTransaction()
                .replace(android.R.id.content, new MainPrefsFragment())
                .commit();
        }

        lastStatus = getString(R.string.settings_status_initializing);
        getFragmentManager().addOnBackStackChangedListener(this::updateActionBar);
        updateActionBar();

        tts = new TextToSpeech(this, status -> runOnUiThread(() -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.JAPAN);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        long ms = (System.nanoTime() - speakStartNs) / 1_000_000L;
                        updateStatus(getString(R.string.settings_status_started, utteranceId, ms));
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        long ms = (System.nanoTime() - speakStartNs) / 1_000_000L;
                        updateStatus(getString(R.string.settings_status_done, utteranceId, ms));
                    }

                    @Override
                    public void onError(String utteranceId) {
                        updateStatus(getString(R.string.settings_status_error, utteranceId));
                    }
                });
                ttsReady = true;
                if (tts.getVoices() != null) {
                    StringBuilder sb = new StringBuilder();
                    for (Voice v : tts.getVoices()) {
                        if (sb.length() > 0) sb.append(',');
                        sb.append(v.getName()).append('@').append(v.getLocale().toLanguageTag());
                    }
                    Log.i("ChibiTtsSettings", "voices=" + sb);
                }
                updateStatus(getString(R.string.settings_status_ready));
            } else {
                updateStatus(getString(R.string.settings_status_init_failed, status));
            }
        }), getPackageName());
    }

    private void updateActionBar() {
        ActionBar ab = getActionBar();
        if (ab == null) return;
        int count = getFragmentManager().getBackStackEntryCount();
        boolean inSub = count > 0;
        ab.setDisplayHomeAsUpEnabled(inSub);
        if (!inSub) {
            ab.setTitle(getString(R.string.app_name));
        } else {
            String tag = getFragmentManager().getBackStackEntryAt(count - 1).getName();
            if ("models".equals(tag)) {
                ab.setTitle(getString(R.string.settings_title_models));
            } else if ("remote_catalog".equals(tag)) {
                ab.setTitle(getString(R.string.settings_title_remote_catalog));
            } else {
                ab.setTitle(getString(R.string.settings_title_debug));
            }
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && getFragmentManager().getBackStackEntryCount() > 0) {
            getFragmentManager().popBackStack();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    SharedPreferences prefs() {
        return getSharedPreferences(ChibiTtsService.PREFS_NAME, Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS);
    }

    String[] labels(int resId) {
        return getResources().getStringArray(resId);
    }

    String releaseReasonLabel(String reason) {
        if (reason == null) return "";
        if ("idle-timeout".equals(reason)) return getString(R.string.release_reason_idle);
        if ("unbind".equals(reason)) return getString(R.string.release_reason_unbind);
        if (reason.startsWith("trim-memory")) return getString(R.string.release_reason_trim);
        if ("low-memory".equals(reason)) return getString(R.string.release_reason_low_memory);
        if ("destroy".equals(reason)) return getString(R.string.release_reason_destroy);
        return reason;
    }

    void updateStatus(String msg) {
        lastStatus = msg;
        runOnUiThread(() -> {
            android.app.Fragment f = getFragmentManager().findFragmentById(android.R.id.content);
            if (f instanceof DebugPrefsFragment) {
                ((DebugPrefsFragment) f).refresh();
            } else if (f instanceof ModelsPrefsFragment) {
                ((ModelsPrefsFragment) f).refresh();
            } else if (f instanceof MainPrefsFragment) {
                ((MainPrefsFragment) f).refresh();
            }
        });
    }

    String getLastStatus() {
        return lastStatus;
    }

    void openDebugScreen() {
        getFragmentManager()
            .beginTransaction()
            .replace(android.R.id.content, new DebugPrefsFragment())
            .addToBackStack("debug")
            .commit();
    }

    void openModelsScreen() {
        getFragmentManager()
            .beginTransaction()
            .replace(android.R.id.content, new ModelsPrefsFragment())
            .addToBackStack("models")
            .commit();
    }

    void openRemoteCatalogScreen() {
        getFragmentManager()
            .beginTransaction()
            .replace(android.R.id.content, new RemoteCatalogFragment())
            .addToBackStack("remote_catalog")
            .commit();
    }

    List<VoiceCatalog.VoiceEntry> currentCatalog() {
        return VoiceCatalog.build(this, new String[] { "yamato", "mio" });
    }

    void speakText(String text, String tag) {
        String fullName = prefs().getString(ChibiTtsService.KEY_DEFAULT_VOICE, ChibiTtsService.VOICE_PREFIX + "mio");
        speakTextWithVoice(text, tag, fullName);
    }

    void speakTextWithVoice(String text, String tag, String voiceName) {
        if (!ttsReady || tts == null) {
            Toast.makeText(this, getString(R.string.settings_toast_engine_init), Toast.LENGTH_SHORT).show();
            return;
        }
        if (text == null || text.trim().isEmpty()) {
            Toast.makeText(this, getString(R.string.settings_toast_text_empty), Toast.LENGTH_SHORT).show();
            return;
        }
        if (voiceName != null && tts.getVoices() != null) {
            for (Voice v : tts.getVoices()) {
                if (voiceName.equals(v.getName())) {
                    tts.setVoice(v);
                    break;
                }
            }
        }
        speakStartNs = System.nanoTime();
        updateStatus(getString(R.string.settings_status_synthesizing, tag));
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, tag);
    }

    void stopSpeaking() {
        if (tts != null) {
            tts.stop();
        }
    }

    void speakSample(boolean longText) {
        speakText(getString(longText ? R.string.sample_long : R.string.sample_short), longText ? "long" : "sample");
    }

    void showCustomTextDialog() {
        EditText edit = new EditText(this);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setMinLines(3);
        edit.setMaxLines(6);
        edit.setHint(getString(R.string.settings_custom_text_hint));
        String prev = prefs().getString(KEY_TEST_TEXT, getString(R.string.sample_short));
        edit.setText(prev);
        edit.setSelection(edit.getText().length());

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_custom_text_title))
            .setView(edit)
            .setPositiveButton(getString(R.string.common_play), (d, which) -> {
                String txt = edit.getText().toString();
                prefs().edit().putString(KEY_TEST_TEXT, txt).apply();
                speakText(txt, "custom");
            })
            .setNeutralButton(getString(R.string.common_paste), null)
            .setNegativeButton(getString(R.string.common_close), null)
            .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            String clip = readClipboardText();
            if (clip == null || clip.isEmpty()) {
                Toast.makeText(this, getString(R.string.settings_toast_clipboard_empty), Toast.LENGTH_SHORT).show();
            } else {
                edit.setText(clip);
                edit.setSelection(edit.getText().length());
            }
        }));
        dialog.show();
    }

    void showNeuttsVoiceDialog(String lang) {
        final List<NeuttsEngine.VoiceEntry> entries = new java.util.ArrayList<>();
        for (NeuttsEngine.VoiceEntry e : NeuttsEngine.allVoiceEntries(this)) {
            if (lang.equals(e.language)) entries.add(e);
        }
        if (entries.isEmpty()) {
            Toast.makeText(this, getString(R.string.settings_toast_no_voices), Toast.LENGTH_SHORT).show();
            return;
        }
        final String key = "en".equals(lang) ? NeuttsEngine.KEY_DEFAULT_EN : NeuttsEngine.KEY_DEFAULT_ZH;
        final String sample = "en".equals(lang)
            ? getString(R.string.settings_neutts_preview_en)
            : getString(R.string.settings_neutts_preview_zh);
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            String sn = entries.get(i).shortName;
            labels[i] = sn + " " + ("en".equals(lang) ? getString(R.string.settings_neutts_lang_en_suffix) : getString(R.string.settings_neutts_lang_zh_suffix))
                + (sn.startsWith("custom-") ? " " + getString(R.string.settings_custom_voice_suffix) : "");
        }
        String cur = prefs().getString(key, entries.get(0).shortName);
        int checked = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).shortName.equals(cur)) {
                checked = i;
                break;
            }
        }
        final int[] selected = new int[] { checked };
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("en".equals(lang) ? getString(R.string.settings_neutts_en_title) : getString(R.string.settings_neutts_zh_title))
            .setSingleChoiceItems(labels, checked, (d, which) -> {
                selected[0] = which;
                speakTextWithVoice(sample, "preview-" + lang, entries.get(which).voiceName);
            })
            .setPositiveButton(R.string.common_decide, (d, w) -> {
                prefs().edit().putString(key, entries.get(selected[0]).shortName).apply();
                updateStatus(lastStatus);
            })
            .setNeutralButton(R.string.common_preview, null)
            .setNegativeButton(getString(R.string.common_cancel), (d, w) -> stopSpeaking())
            .setOnCancelListener(d -> stopSpeaking())
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
            speakTextWithVoice(sample, "preview-" + lang, entries.get(selected[0]).voiceName)
        ));
        dialog.show();
    }

    void startNeuModelDownload() {
        if (modelDownloading) {
            Toast.makeText(this, getString(R.string.settings_toast_downloading), Toast.LENGTH_SHORT).show();
            return;
        }
        modelDownloading = true;
        long startNs = System.nanoTime();
        updateStatus(getString(R.string.settings_status_downloading_neutts));
        new Thread(() -> {
            try {
                NeuttsEngine.downloadModels(this, (stage, done, total) -> {
                    int pct = total > 0 ? (int)(done * 100 / total) : 0;
                    updateStatus(getString(R.string.settings_status_downloading_progress, stage, pct));
                });
                long ms = (System.nanoTime() - startNs) / 1_000_000L;
                Log.i("ChibiTtsSettings", "neu model download done in " + ms + "ms");
                runOnUiThread(() -> {
                    modelDownloading = false;
                    Toast.makeText(this, getString(R.string.settings_toast_neutts_downloaded, ms), Toast.LENGTH_LONG).show();
                    updateStatus(getString(R.string.settings_status_neutts_download_done, ms));
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    modelDownloading = false;
                    Toast.makeText(this, getString(R.string.settings_toast_neutts_download_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                    updateStatus(getString(R.string.settings_status_neutts_download_failed, e.getMessage()));
                });
            }
        }, "neutts-download").start();
    }

    void openMtvFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_OPEN_MTV);
    }

    void promptMtvImport(Uri uri) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(16 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);
        EditText transcript = new EditText(this);
        transcript.setHint(getString(R.string.settings_mtv_transcript_hint));
        transcript.setSingleLine(false);
        layout.addView(transcript);
        EditText lang = new EditText(this);
        lang.setHint(getString(R.string.settings_mtv_lang_hint));
        lang.setText("en");
        layout.addView(lang);
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_mtv_import_title))
            .setView(layout)
            .setPositiveButton(getString(R.string.settings_mtv_import_positive), (d, w) -> importMtvFromUri(uri, transcript.getText().toString(), lang.getText().toString().trim()))
            .setNegativeButton(getString(R.string.common_cancel), null)
            .show();
    }

    private void importMtvFromUri(Uri uri, String transcript, String lang) {
        String name = queryDisplayName(uri);
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                Toast.makeText(this, getString(R.string.settings_toast_file_open_failed), Toast.LENGTH_LONG).show();
                return;
            }
            NeuttsEngine.VoiceEntry e = NeuttsEngine.importMtv(this, in, name, transcript, lang);
            Toast.makeText(this, getString(R.string.settings_toast_mtv_added, e.shortName), Toast.LENGTH_LONG).show();
            updateStatus(lastStatus);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.settings_toast_mtv_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private String readClipboardText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return null;
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        CharSequence cs = clip.getItemAt(0).coerceToText(this);
        return cs != null ? cs.toString() : null;
    }

    void openModelFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_OPEN_MODEL);
    }

    void openDictFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_OPEN_DICT);
    }

    void importDictFromClipboard() {
        String text = readClipboardText();
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, getString(R.string.settings_toast_clipboard_empty), Toast.LENGTH_SHORT).show();
            return;
        }
        saveCustomDict(text);
    }

    void showModelVoicesDialog(VoiceCatalog.ModelInfo target, String[] builtin) {
        String fname = target.file.getName();
        Set<String> current = VoiceCatalog.getEnabledVoices(this, fname, target.voices, builtin);
        boolean[] checked = new boolean[target.voices.length];
        for (int i = 0; i < target.voices.length; i++) {
            checked[i] = current.contains(target.voices[i]);
        }
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_models_voices_title, fname))
            .setMultiChoiceItems(target.voices, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
            .setPositiveButton(getString(R.string.common_save), (d, w) -> {
                Set<String> next = new HashSet<>();
                for (int i = 0; i < target.voices.length; i++) {
                    if (checked[i]) next.add(target.voices[i]);
                }
                VoiceCatalog.setEnabledVoices(this, fname, next);
                Toast.makeText(this, getString(R.string.settings_toast_voices_enabled, fname, next.size()), Toast.LENGTH_SHORT).show();
                updateStatus(lastStatus);
            })
            .setNeutralButton(getString(R.string.settings_delete_model), (d, w) -> new AlertDialog.Builder(this)
                .setTitle(getString(R.string.settings_delete_model_title))
                .setMessage(getString(R.string.settings_delete_model_message, fname))
                .setPositiveButton(getString(R.string.common_delete), (d2, w2) -> {
                    if (target.file.delete()) {
                        VoiceCatalog.clearModelPrefs(this, fname);
                        Toast.makeText(this, getString(R.string.settings_toast_model_deleted, fname), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, getString(R.string.settings_toast_delete_failed), Toast.LENGTH_SHORT).show();
                    }
                    updateStatus(lastStatus);
                })
                .setNegativeButton(getString(R.string.common_cancel), null)
                .show())
            .setNegativeButton(getString(R.string.common_cancel), null)
            .show();
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.trim().isEmpty()) {
                    return name.trim();
                }
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return (last != null && !last.isEmpty()) ? last : "custom-model.gguf";
    }

    private void importModelFromUri(Uri uri) {
        File dir = VoiceCatalog.modelsDir(this);
        if (!dir.exists() && !dir.mkdirs()) {
            Toast.makeText(this, getString(R.string.settings_toast_mkdir_failed), Toast.LENGTH_LONG).show();
            return;
        }
        String rawName = queryDisplayName(uri).replaceAll("[/\\\\]", "_");
        if (!rawName.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
            rawName = rawName + ".gguf";
        }
        File dst = new File(dir, rawName);
        File tmp = new File(dir, rawName + ".tmp");
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) {
                Toast.makeText(this, getString(R.string.settings_toast_file_open_failed), Toast.LENGTH_LONG).show();
                return;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        } catch (Exception e) {
            tmp.delete();
            Toast.makeText(this, getString(R.string.settings_toast_model_read_error, e.getMessage()), Toast.LENGTH_LONG).show();
            return;
        }

        String[] voices = NativeTts.nativeInspectTtsFile(tmp.getAbsolutePath());
        if (voices == null || voices.length == 0) {
            tmp.delete();
            Toast.makeText(this, getString(R.string.settings_toast_invalid_gguf), Toast.LENGTH_LONG).show();
            return;
        }
        if (dst.exists()) {
            dst.delete();
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            Toast.makeText(this, getString(R.string.settings_toast_model_save_failed), Toast.LENGTH_LONG).show();
            return;
        }
        Set<String> defEnabled = VoiceCatalog.defaultEnabledVoices(voices, new String[] { "yamato", "mio" });
        VoiceCatalog.setEnabledVoices(this, rawName, defEnabled);
        Toast.makeText(this,
            getString(R.string.settings_toast_model_added, rawName, String.join(", ", defEnabled)),
            Toast.LENGTH_LONG).show();
        updateStatus(lastStatus);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;

        if (requestCode == REQ_OPEN_MODEL) {
            importModelFromUri(uri);
        } else if (requestCode == REQ_OPEN_MTV) {
            promptMtvImport(uri);
        } else if (requestCode == REQ_OPEN_DICT) {
            try (InputStream in = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                if (in == null) return;
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                saveCustomDict(out.toString(StandardCharsets.UTF_8.name()));
            } catch (Exception e) {
                Toast.makeText(this, getString(R.string.settings_toast_dict_read_error, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        }
    }

    void saveCustomDict(String tsv) {
        File dst = new File(getFilesDir(), ChibiTtsService.CUSTOM_DICT_FILE);
        try {
            if (tsv == null || tsv.trim().isEmpty()) {
                if (dst.exists()) {
                    dst.delete();
                }
                NativeTts.nativeSetCustomDict("");
                Toast.makeText(this, getString(R.string.settings_toast_dict_cleared), Toast.LENGTH_SHORT).show();
            } else {
                try (FileOutputStream out = new FileOutputStream(dst)) {
                    out.write(tsv.getBytes(StandardCharsets.UTF_8));
                }
                int count = NativeTts.nativeSetCustomDict(tsv);
                Toast.makeText(this, getString(R.string.settings_toast_dict_updated, Math.max(count, 0)), Toast.LENGTH_SHORT).show();
            }
            updateStatus(lastStatus);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.settings_toast_dict_save_error, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    int countCustomDictEntries() {
        File f = new File(getFilesDir(), ChibiTtsService.CUSTOM_DICT_FILE);
        int lines = 0;
        if (f.isFile()) {
            try {
                String content = ChibiTtsService.readUtf8File(f);
                for (String raw : content.split("\n")) {
                    String s = raw.trim();
                    if (!s.isEmpty() && !s.startsWith("#") && (s.contains("\t") || s.contains(","))) {
                        lines++;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return lines;
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    public static class MainPrefsFragment extends PreferenceFragment {
        private CheckBoxPreference pEnableJa;
        private CheckBoxPreference pEnableNeutts;
        private Preference pNeuttsEn;
        private Preference pNeuttsZh;
        private Preference pEngineStatus;
        private Preference pDownloadNeu;
        private Preference pImportMtv;
        private Preference pVoice;
        private Preference pReader;
        private Preference pManageModels;
        private Preference pPitchRange;
        private Preference pSentencePause;
        private Preference pCommaPause;
        private Preference pGain;
        private Preference pImportFile;
        private Preference pDebug;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            SettingsActivity act = (SettingsActivity) getActivity();
            PreferenceScreen root = getPreferenceManager().createPreferenceScreen(act);

            PreferenceCategory catEngines = new PreferenceCategory(act);
            catEngines.setTitle(R.string.settings_cat_engines);
            root.addPreference(catEngines);

            pEnableJa = new CheckBoxPreference(act);
            pEnableJa.setTitle(R.string.settings_enable_ja_title);
            pEnableJa.setSummaryOn(R.string.settings_summary_on);
            pEnableJa.setSummaryOff(R.string.settings_summary_off);
            pEnableJa.setOnPreferenceChangeListener((p, v) -> {
                act.prefs().edit().putBoolean(ChibiTtsService.KEY_ENABLE_JA, (Boolean) v).apply();
                refresh();
                return true;
            });
            catEngines.addPreference(pEnableJa);

            pEnableNeutts = new CheckBoxPreference(act);
            pEnableNeutts.setTitle(R.string.settings_enable_neutts_title);
            pEnableNeutts.setSummaryOn(R.string.settings_summary_on);
            pEnableNeutts.setSummaryOff(R.string.settings_summary_off);
            pEnableNeutts.setOnPreferenceChangeListener((p, v) -> {
                act.prefs().edit().putBoolean(NeuttsEngine.KEY_ENABLE_NEUTTS, (Boolean) v).apply();
                refresh();
                return true;
            });
            catEngines.addPreference(pEnableNeutts);

            pNeuttsEn = new Preference(act);
            pNeuttsEn.setTitle(R.string.settings_pref_neutts_en);
            pNeuttsEn.setOnPreferenceClickListener(p -> {
                act.showNeuttsVoiceDialog("en");
                return true;
            });
            catEngines.addPreference(pNeuttsEn);

            pNeuttsZh = new Preference(act);
            pNeuttsZh.setTitle(R.string.settings_pref_neutts_zh);
            pNeuttsZh.setOnPreferenceClickListener(p -> {
                act.showNeuttsVoiceDialog("zh");
                return true;
            });
            catEngines.addPreference(pNeuttsZh);

            pEngineStatus = new Preference(act);
            pEngineStatus.setTitle(R.string.settings_pref_engine_status);
            pEngineStatus.setSelectable(false);
            catEngines.addPreference(pEngineStatus);

            pDownloadNeu = new Preference(act);
            pDownloadNeu.setTitle(R.string.settings_pref_download_neutts);
            pDownloadNeu.setOnPreferenceClickListener(p -> {
                act.startNeuModelDownload();
                return true;
            });
            catEngines.addPreference(pDownloadNeu);

            pImportMtv = new Preference(act);
            pImportMtv.setTitle(R.string.settings_pref_import_mtv);
            pImportMtv.setSummary(R.string.settings_pref_import_mtv_summary);
            pImportMtv.setOnPreferenceClickListener(p -> {
                act.openMtvFilePicker();
                return true;
            });
            catEngines.addPreference(pImportMtv);

            PreferenceCategory catVoice = new PreferenceCategory(act);
            catVoice.setTitle(R.string.settings_cat_voice);
            root.addPreference(catVoice);

            pVoice = new Preference(act);
            pVoice.setTitle(R.string.settings_pref_default_voice);
            pVoice.setOnPreferenceClickListener(p -> {
                List<VoiceCatalog.VoiceEntry> entries = act.currentCatalog();
                String cur = act.prefs().getString(ChibiTtsService.KEY_DEFAULT_VOICE, ChibiTtsService.VOICE_PREFIX + "mio");
                String[] labels = new String[entries.size()];
                int checked = 0;
                for (int i = 0; i < entries.size(); i++) {
                    labels[i] = entries.get(i).displayLabel;
                    if (entries.get(i).voiceName.equals(cur)) {
                        checked = i;
                    }
                }
                final int[] selected = new int[] { checked };
                AlertDialog dialog = new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_dialog_default_voice_title)
                    .setSingleChoiceItems(labels, checked, (d, which) -> {
                        selected[0] = which;
                        act.speakTextWithVoice(act.getString(R.string.sample_preview), "preview", entries.get(which).voiceName);
                    })
                    .setPositiveButton(R.string.common_decide, (d, w) -> {
                        act.prefs().edit().putString(ChibiTtsService.KEY_DEFAULT_VOICE, entries.get(selected[0]).voiceName).apply();
                        refresh();
                    })
                    .setNeutralButton(R.string.common_preview, null)
                    .setNegativeButton(getString(R.string.common_cancel), (d, w) -> act.stopSpeaking())
                    .setOnCancelListener(d -> act.stopSpeaking())
                    .create();
                dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    act.speakTextWithVoice(act.getString(R.string.sample_preview), "preview", entries.get(selected[0]).voiceName)
                ));
                dialog.show();
                return true;
            });
            catVoice.addPreference(pVoice);

            pReader = new Preference(act);
            pReader.setTitle(R.string.settings_pref_reader);
            pReader.setOnPreferenceClickListener(p -> {
                String cur = act.prefs().getString(ChibiTtsService.KEY_READER, ChibiTtsService.READER_LEXIBIT);
                int checked = ChibiTtsService.READER_CHIBI.equals(cur) ? 1 : 0;
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_reader)
                    .setSingleChoiceItems(act.labels(R.array.reader_labels), checked, (d, which) -> {
                        act.prefs().edit().putString(ChibiTtsService.KEY_READER, READER_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catVoice.addPreference(pReader);

            Preference pSample = new Preference(act);
            pSample.setTitle(R.string.settings_pref_sample);
            pSample.setSummary(R.string.settings_pref_sample_summary);
            pSample.setOnPreferenceClickListener(p -> {
                act.speakSample(false);
                return true;
            });
            catVoice.addPreference(pSample);

            Preference pCustomText = new Preference(act);
            pCustomText.setTitle(R.string.settings_pref_custom_text);
            pCustomText.setSummary(R.string.settings_pref_custom_text_summary);
            pCustomText.setOnPreferenceClickListener(p -> {
                act.showCustomTextDialog();
                return true;
            });
            catVoice.addPreference(pCustomText);

            PreferenceCategory catModels = new PreferenceCategory(act);
            catModels.setTitle(R.string.settings_cat_models);
            root.addPreference(catModels);

            Preference pRemoteCatalog = new Preference(act);
            pRemoteCatalog.setTitle(R.string.settings_pref_remote_catalog);
            pRemoteCatalog.setSummary(R.string.settings_pref_remote_catalog_summary);
            pRemoteCatalog.setOnPreferenceClickListener(p -> {
                act.openRemoteCatalogScreen();
                return true;
            });
            catModels.addPreference(pRemoteCatalog);

            Preference pAddModel = new Preference(act);
            pAddModel.setTitle(R.string.settings_pref_add_model);
            pAddModel.setSummary(R.string.settings_pref_add_model_summary);
            pAddModel.setOnPreferenceClickListener(p -> {
                act.openModelFilePicker();
                return true;
            });
            catModels.addPreference(pAddModel);

            pManageModels = new Preference(act);
            pManageModels.setTitle(R.string.settings_pref_manage_models);
            pManageModels.setOnPreferenceClickListener(p -> {
                act.openModelsScreen();
                return true;
            });
            catModels.addPreference(pManageModels);

            PreferenceCategory catTuning = new PreferenceCategory(act);
            catTuning.setTitle(R.string.settings_cat_tuning);
            root.addPreference(catTuning);

            pPitchRange = new Preference(act);
            pPitchRange.setTitle(R.string.settings_pref_pitch_range);
            pPitchRange.setOnPreferenceClickListener(p -> {
                float cur = act.prefs().getFloat(ChibiTtsService.KEY_PITCH_RANGE, ChibiTtsService.DEFAULT_PITCH_RANGE);
                int checked = findFloatIndex(PITCH_RANGE_VALUES, cur, 2);
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_pitch_range)
                    .setSingleChoiceItems(act.labels(R.array.pitch_range_labels), checked, (d, which) -> {
                        act.prefs().edit().putFloat(ChibiTtsService.KEY_PITCH_RANGE, PITCH_RANGE_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catTuning.addPreference(pPitchRange);

            pSentencePause = new Preference(act);
            pSentencePause.setTitle(R.string.settings_pref_sentence_pause);
            pSentencePause.setOnPreferenceClickListener(p -> {
                int cur = act.prefs().getInt(ChibiTtsService.KEY_SENTENCE_PAUSE_MS, ChibiTtsService.DEFAULT_SENTENCE_PAUSE_MS);
                int checked = findIntIndex(SENTENCE_PAUSE_VALUES, cur, 2);
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_sentence_pause)
                    .setSingleChoiceItems(act.labels(R.array.sentence_pause_labels), checked, (d, which) -> {
                        act.prefs().edit().putInt(ChibiTtsService.KEY_SENTENCE_PAUSE_MS, SENTENCE_PAUSE_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catTuning.addPreference(pSentencePause);

            pCommaPause = new Preference(act);
            pCommaPause.setTitle(R.string.settings_pref_comma_pause);
            pCommaPause.setOnPreferenceClickListener(p -> {
                int cur = act.prefs().getInt(ChibiTtsService.KEY_COMMA_PAUSE_MS, ChibiTtsService.DEFAULT_COMMA_PAUSE_MS);
                int checked = findIntIndex(COMMA_PAUSE_VALUES, cur, 2);
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_comma_pause)
                    .setSingleChoiceItems(act.labels(R.array.comma_pause_labels), checked, (d, which) -> {
                        act.prefs().edit().putInt(ChibiTtsService.KEY_COMMA_PAUSE_MS, COMMA_PAUSE_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catTuning.addPreference(pCommaPause);

            pGain = new Preference(act);
            pGain.setTitle(R.string.settings_pref_gain);
            pGain.setOnPreferenceClickListener(p -> {
                float cur = act.prefs().getFloat(ChibiTtsService.KEY_GAIN, ChibiTtsService.DEFAULT_GAIN);
                int checked = findFloatIndex(GAIN_VALUES, cur, 1);
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_gain)
                    .setSingleChoiceItems(act.labels(R.array.gain_labels), checked, (d, which) -> {
                        act.prefs().edit().putFloat(ChibiTtsService.KEY_GAIN, GAIN_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catTuning.addPreference(pGain);

            Preference pReset = new Preference(act);
            pReset.setTitle(R.string.settings_pref_reset_tuning);
            pReset.setOnPreferenceClickListener(p -> {
                act.prefs().edit()
                    .putFloat(ChibiTtsService.KEY_PITCH_RANGE, ChibiTtsService.DEFAULT_PITCH_RANGE)
                    .putInt(ChibiTtsService.KEY_SENTENCE_PAUSE_MS, ChibiTtsService.DEFAULT_SENTENCE_PAUSE_MS)
                    .putInt(ChibiTtsService.KEY_COMMA_PAUSE_MS, ChibiTtsService.DEFAULT_COMMA_PAUSE_MS)
                    .putFloat(ChibiTtsService.KEY_GAIN, ChibiTtsService.DEFAULT_GAIN)
                    .apply();
                refresh();
                Toast.makeText(act, R.string.settings_toast_tuning_reset, Toast.LENGTH_SHORT).show();
                return true;
            });
            catTuning.addPreference(pReset);

            PreferenceCategory catDict = new PreferenceCategory(act);
            catDict.setTitle(R.string.settings_cat_dict);
            root.addPreference(catDict);

            pImportFile = new Preference(act);
            pImportFile.setTitle(R.string.settings_pref_import_file);
            pImportFile.setOnPreferenceClickListener(p -> {
                act.openDictFilePicker();
                return true;
            });
            catDict.addPreference(pImportFile);

            Preference pImportClip = new Preference(act);
            pImportClip.setTitle(R.string.settings_pref_import_clipboard);
            pImportClip.setSummary(R.string.settings_pref_import_clipboard_summary);
            pImportClip.setOnPreferenceClickListener(p -> {
                act.importDictFromClipboard();
                return true;
            });
            catDict.addPreference(pImportClip);

            Preference pClearDict = new Preference(act);
            pClearDict.setTitle(R.string.settings_pref_clear_dict);
            pClearDict.setOnPreferenceClickListener(p -> {
                act.saveCustomDict("");
                return true;
            });
            catDict.addPreference(pClearDict);

            PreferenceCategory catOther = new PreferenceCategory(act);
            catOther.setTitle(R.string.settings_cat_other);
            root.addPreference(catOther);

            Preference pSysTts = new Preference(act);
            pSysTts.setTitle(R.string.settings_pref_sys_tts);
            pSysTts.setSummary(R.string.settings_pref_sys_tts_summary);
            pSysTts.setOnPreferenceClickListener(p -> {
                Intent intent = new Intent("com.android.settings.TTS_SETTINGS");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return true;
            });
            catOther.addPreference(pSysTts);

            pDebug = new Preference(act);
            pDebug.setTitle(R.string.settings_pref_debug);
            pDebug.setOnPreferenceClickListener(p -> {
                act.openDebugScreen();
                return true;
            });
            catOther.addPreference(pDebug);

            setPreferenceScreen(root);
            refresh();
        }

        @Override
        public void onResume() {
            super.onResume();
            refresh();
        }

        void refresh() {
            SettingsActivity act = (SettingsActivity) getActivity();
            if (act == null || pVoice == null) return;
            SharedPreferences p = act.prefs();

            pEnableJa.setChecked(p.getBoolean(ChibiTtsService.KEY_ENABLE_JA, true));
            pEnableNeutts.setChecked(p.getBoolean(NeuttsEngine.KEY_ENABLE_NEUTTS, true));
            pNeuttsEn.setSummary(p.getString(NeuttsEngine.KEY_DEFAULT_EN, "arthur"));
            pNeuttsZh.setSummary(p.getString(NeuttsEngine.KEY_DEFAULT_ZH, "wei"));
            boolean jaLoaded = p.getBoolean(ChibiTtsService.KEY_STATUS_JA_LOADED, false);
            boolean ntLoaded = p.getBoolean(ChibiTtsService.KEY_STATUS_NEUTTS_LOADED, false);
            String reason = p.getString(ChibiTtsService.KEY_STATUS_LAST_RELEASE, "");
            long updated = p.getLong(ChibiTtsService.KEY_STATUS_UPDATED, 0L);
            String modelText = NeuttsEngine.isModelPresent(act)
                ? act.getString(R.string.settings_model_status_yes)
                : act.getString(R.string.settings_model_status_no, NeuttsEngine.missingReason(act));
            String jaState = act.getString(jaLoaded ? R.string.settings_state_loaded : R.string.settings_state_released);
            String ntState = act.getString(ntLoaded ? R.string.settings_state_loaded : R.string.settings_state_released);
            String statusText = act.getString(R.string.settings_status_summary, jaState, ntState, modelText);
            if (!reason.isEmpty() && updated > 0) {
                statusText += " " + act.getString(R.string.settings_status_last_release,
                    act.releaseReasonLabel(reason), DateFormat.format("HH:mm:ss", updated));
            }
            pEngineStatus.setSummary(statusText);
            pDownloadNeu.setSummary(NeuttsEngine.isModelPresent(act)
                ? act.getString(R.string.settings_download_ready)
                : act.getString(R.string.settings_download_missing, NeuttsEngine.missingReason(act)));
            int customVoices = Math.max(0, NeuttsEngine.allVoiceEntries(act).size() - NeuttsEngine.builtinVoiceCount());
            pImportMtv.setSummary(act.getString(R.string.settings_custom_voices_summary, customVoices));

            List<VoiceCatalog.VoiceEntry> entries = act.currentCatalog();
            String savedVoice = p.getString(ChibiTtsService.KEY_DEFAULT_VOICE, ChibiTtsService.VOICE_PREFIX + "mio");
            String voiceLabel = savedVoice;
            for (VoiceCatalog.VoiceEntry e : entries) {
                if (e.voiceName.equals(savedVoice)) {
                    voiceLabel = e.displayLabel;
                    break;
                }
            }
            pVoice.setSummary(voiceLabel);

            String reader = p.getString(ChibiTtsService.KEY_READER, ChibiTtsService.READER_LEXIBIT);
            String[] readerLabels = act.labels(R.array.reader_labels);
            pReader.setSummary(ChibiTtsService.READER_CHIBI.equals(reader) ? readerLabels[1] : readerLabels[0]);

            List<VoiceCatalog.ModelInfo> extModels = VoiceCatalog.listExternalModels(act);
            pManageModels.setSummary(act.getString(R.string.settings_external_models_summary, extModels.size(), entries.size()));

            float pitchRange = p.getFloat(ChibiTtsService.KEY_PITCH_RANGE, ChibiTtsService.DEFAULT_PITCH_RANGE);
            int sentencePause = p.getInt(ChibiTtsService.KEY_SENTENCE_PAUSE_MS, ChibiTtsService.DEFAULT_SENTENCE_PAUSE_MS);
            int commaPause = p.getInt(ChibiTtsService.KEY_COMMA_PAUSE_MS, ChibiTtsService.DEFAULT_COMMA_PAUSE_MS);
            float gain = p.getFloat(ChibiTtsService.KEY_GAIN, ChibiTtsService.DEFAULT_GAIN);

            pPitchRange.setSummary(String.format(Locale.US, "%.2f", pitchRange));
            pSentencePause.setSummary(sentencePause + " ms");
            pCommaPause.setSummary(commaPause + " ms");
            pGain.setSummary(String.format(Locale.US, "%.2fx", gain));

            int dictCount = act.countCustomDictEntries();
            pImportFile.setSummary(act.getString(R.string.settings_dict_summary, dictCount));

            String mode = p.getString(ChibiTtsService.KEY_PERF_MODE, ChibiTtsService.MODE_4T_COMMA);
            int modeIdx = findModeIndex(mode);
            pDebug.setSummary(act.labels(R.array.mode_labels)[modeIdx]);
        }
    }

    public static class ModelsPrefsFragment extends PreferenceFragment {
        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            refresh();
        }

        @Override
        public void onResume() {
            super.onResume();
            refresh();
        }

        void refresh() {
            SettingsActivity act = (SettingsActivity) getActivity();
            if (act == null) return;
            PreferenceScreen root = getPreferenceManager().createPreferenceScreen(act);

            PreferenceCategory catAdd = new PreferenceCategory(act);
            catAdd.setTitle(R.string.settings_cat_add);
            root.addPreference(catAdd);

            Preference pRemote = new Preference(act);
            pRemote.setTitle(R.string.settings_pref_remote_catalog);
            pRemote.setSummary(R.string.settings_pref_remote_catalog_summary);
            pRemote.setOnPreferenceClickListener(p -> {
                act.openRemoteCatalogScreen();
                return true;
            });
            catAdd.addPreference(pRemote);

            Preference pAdd = new Preference(act);
            pAdd.setTitle(R.string.settings_pref_add_from_file);
            pAdd.setSummary(R.string.settings_pref_add_from_file_summary);
            pAdd.setOnPreferenceClickListener(p -> {
                act.openModelFilePicker();
                return true;
            });
            catAdd.addPreference(pAdd);

            PreferenceCategory catList = new PreferenceCategory(act);
            catList.setTitle(R.string.settings_cat_imported);
            root.addPreference(catList);

            List<VoiceCatalog.ModelInfo> models = VoiceCatalog.listExternalModels(act);
            String[] builtin = new String[] { "yamato", "mio" };
            if (models.isEmpty()) {
                Preference pEmpty = new Preference(act);
                pEmpty.setTitle(R.string.settings_empty_models_title);
                pEmpty.setSummary(R.string.settings_empty_models_summary);
                pEmpty.setSelectable(false);
                catList.addPreference(pEmpty);
            } else {
                for (VoiceCatalog.ModelInfo mi : models) {
                    String fname = mi.file.getName();
                    double mb = mi.file.length() / (1024.0 * 1024.0);
                    Set<String> enabled = VoiceCatalog.getEnabledVoices(act, fname, mi.voices, builtin);
                    List<String> enabledOrdered = new java.util.ArrayList<>();
                    for (String v : mi.voices) {
                        if (enabled.contains(v)) enabledOrdered.add(v);
                    }
                    String enabledText = enabledOrdered.isEmpty() ? act.getString(R.string.settings_none) : String.join(", ", enabledOrdered);

                    Preference row = new Preference(act);
                    row.setTitle(fname);
                    row.setSummary(String.format(Locale.US, act.getString(R.string.settings_model_row_summary),
                        mb, enabledText, enabledOrdered.size(), mi.voices.length));
                    row.setOnPreferenceClickListener(p -> {
                        act.showModelVoicesDialog(mi, builtin);
                        return true;
                    });
                    catList.addPreference(row);
                }
            }
            setPreferenceScreen(root);
        }
    }

    public static class DebugPrefsFragment extends PreferenceFragment {
        private Preference pStatus;
        private Preference pMode;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            SettingsActivity act = (SettingsActivity) getActivity();
            PreferenceScreen root = getPreferenceManager().createPreferenceScreen(act);

            PreferenceCategory catDiag = new PreferenceCategory(act);
            catDiag.setTitle(R.string.settings_cat_diag);
            root.addPreference(catDiag);

            pStatus = new Preference(act);
            pStatus.setTitle(R.string.settings_pref_status);
            pStatus.setSelectable(false);
            catDiag.addPreference(pStatus);

            pMode = new Preference(act);
            pMode.setTitle(R.string.settings_pref_mode);
            pMode.setOnPreferenceClickListener(p -> {
                String cur = act.prefs().getString(ChibiTtsService.KEY_PERF_MODE, ChibiTtsService.MODE_4T_COMMA);
                int checked = findModeIndex(cur);
                new AlertDialog.Builder(act)
                    .setTitle(R.string.settings_pref_mode)
                    .setSingleChoiceItems(act.labels(R.array.mode_labels), checked, (d, which) -> {
                        act.prefs().edit().putString(ChibiTtsService.KEY_PERF_MODE, MODE_VALUES[which]).apply();
                        refresh();
                        d.dismiss();
                    })
                    .setNegativeButton(getString(R.string.common_cancel), null)
                    .show();
                return true;
            });
            catDiag.addPreference(pMode);

            Preference pStop = new Preference(act);
            pStop.setTitle(R.string.settings_pref_stop);
            pStop.setSummary(R.string.settings_pref_stop_summary);
            pStop.setOnPreferenceClickListener(p -> {
                act.stopSpeaking();
                return true;
            });
            catDiag.addPreference(pStop);

            Preference pLong = new Preference(act);
            pLong.setTitle(R.string.settings_pref_long);
            pLong.setSummary(R.string.settings_pref_long_summary);
            pLong.setOnPreferenceClickListener(p -> {
                act.speakSample(true);
                return true;
            });
            catDiag.addPreference(pLong);

            setPreferenceScreen(root);
            refresh();
        }

        @Override
        public void onResume() {
            super.onResume();
            refresh();
        }

        void refresh() {
            SettingsActivity act = (SettingsActivity) getActivity();
            if (act == null || pStatus == null) return;
            pStatus.setSummary(act.getLastStatus());
            String mode = act.prefs().getString(ChibiTtsService.KEY_PERF_MODE, ChibiTtsService.MODE_4T_COMMA);
            pMode.setSummary(act.labels(R.array.mode_labels)[findModeIndex(mode)]);
        }
    }

    private static int findFloatIndex(float[] arr, float val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (Math.abs(arr[i] - val) < 0.01f) return i;
        }
        return fallback;
    }

    private static int findIntIndex(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return fallback;
    }

    private static int findModeIndex(String mode) {
        for (int i = 0; i < MODE_VALUES.length; i++) {
            if (MODE_VALUES[i].equals(mode)) return i;
        }
        return 2;
    }
}

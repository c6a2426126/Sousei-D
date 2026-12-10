package com.example.gptvoicevoxapplication;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private TextView recipeName;
    private TextView stepNumber;
    private TextView stepTitle;
    private TextView stepDetail;
    private TextView timerText;

    private Button nextButton;
    private Button backButton;
    private Button voiceButton;
    private Button readButton;

    private SpeechRecognizer speechRecognizer;
    private MediaPlayer mediaPlayer;

    private int currentStep = 0;

    private boolean isListening = false;
    private boolean isRecognizing = false;
    private boolean isSpeaking = false;

    private int speakRequestId = 0;

    private File audioFile;

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private static final String VOICEVOX_BASE_URL = "https://www.sohome.net/voicevox";

    private static final String API_KEY = "ad29039a79754f8ee01d67dd80c9dbc283064f1c851823879d4fce4b23ba43fc";

    // ずんだもん（ノーマル）
    private static final int SPEAKER_ID = 3;

    private final String[][] steps = {
            {
                    "材料を切ります",
                    "鶏肉はひと口大に、玉ねぎとパプリカは食べやすい大きさに切ります。"
            },
            {
                    "鶏肉を焼きます",
                    "フライパンに油を入れ、中火で鶏肉を焼きます。"
            },
            {
                    "野菜を炒めます",
                    "玉ねぎとパプリカを加えて炒めます。"
            },
            {
                    "トマトで煮込みます",
                    "トマトを加えて弱火で10分ほど煮込んだら完成です。"
            }
    };

    private final Runnable restartListening = () -> {
        if (isListening && !isRecognizing && !isSpeaking) {
            startListening();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        recipeName = findViewById(R.id.recipeName);
        stepNumber = findViewById(R.id.stepNumber);
        stepTitle = findViewById(R.id.stepTitle);
        stepDetail = findViewById(R.id.stepDetail);
        timerText = findViewById(R.id.timerText);

        nextButton = findViewById(R.id.nextButton);
        backButton = findViewById(R.id.backButton);
        voiceButton = findViewById(R.id.voiceButton);
        readButton = findViewById(R.id.readButton);

        recipeName.setText("鶏肉と野菜のトマト煮");

        showStep();

        nextButton.setOnClickListener(v -> nextStep());
        backButton.setOnClickListener(v -> backStep());
        readButton.setOnClickListener(v -> readStep());

        voiceButton.setOnClickListener(v -> {
            if (isListening) {
                stopVoiceRecognition();
            } else {
                checkPermissionAndStart();
            }
        });

        // 最初の工程を自動で読み上げる
        readStep();
    }

    // -------------------------
    // VOICEVOX音声合成
    // -------------------------

    private void readStep() {
        String text = steps[currentStep][0] + "。" +
                steps[currentStep][1];

        // 読み上げ中はマイクを停止
        pauseListeningForSpeech();

        isSpeaking = true;

        int requestId = ++speakRequestId;

        executor.execute(() -> {
            try {
                byte[] wavData = createVoicevoxAudio(text);

                File file = File.createTempFile(
                        "voicevox_", ".wav", getCacheDir());

                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(wavData);
                }

                handler.post(() -> {
                    if (isFinishing() || requestId != speakRequestId) {
                        file.delete();
                        return;
                    }

                    playVoicevoxAudio(file);
                });

            } catch (Exception e) {
                handler.post(() -> {
                    if (requestId != speakRequestId) return;

                    Toast.makeText(
                            this,
                            "VOICEVOXの音声取得に失敗しました：" + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                    finishSpeaking();
                });
            }
        });
    }

    // VOICEVOX APIに接続してWAVデータを取得
    private byte[] createVoicevoxAudio(String text) throws Exception {

        String baseUrl = VOICEVOX_BASE_URL;

        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }

        String encodedText = URLEncoder.encode(
                text, StandardCharsets.UTF_8.name());

        String queryUrl = baseUrl
                + "/audio_query?text=" + encodedText
                + "&speaker=" + SPEAKER_ID;

        // 音声クエリを取得
        HttpURLConnection queryConnection =
                (HttpURLConnection) new URL(queryUrl).openConnection();

        try {
            queryConnection.setRequestMethod("POST");
            queryConnection.setConnectTimeout(15000);
            queryConnection.setReadTimeout(60000);
            queryConnection.setRequestProperty("Accept", "application/json");

            if (!API_KEY.isEmpty()
                    && !API_KEY.equals("ここに新しいAPIキー")) {
                queryConnection.setRequestProperty("X-API-Key", API_KEY);
            }

            int queryCode = queryConnection.getResponseCode();

            if (queryCode < 200 || queryCode >= 300) {
                throw new Exception("音声クエリ取得エラー：" + queryCode);
            }

            String queryJson;

            try (InputStream input = queryConnection.getInputStream()) {
                queryJson = new String(
                        readAllBytes(input), StandardCharsets.UTF_8);
            }

            JSONObject audioQuery = new JSONObject(queryJson);

            // 音声を合成
            String synthesisUrl = baseUrl
                    + "/synthesis?speaker=" + SPEAKER_ID;

            HttpURLConnection synthesisConnection =
                    (HttpURLConnection) new URL(synthesisUrl).openConnection();

            try {
                synthesisConnection.setRequestMethod("POST");
                synthesisConnection.setDoOutput(true);
                synthesisConnection.setConnectTimeout(15000);
                synthesisConnection.setReadTimeout(60000);

                synthesisConnection.setRequestProperty(
                        "Content-Type", "application/json");

                synthesisConnection.setRequestProperty(
                        "Accept", "audio/wav");

                if (!API_KEY.isEmpty()
                        && !API_KEY.equals("ここに新しいAPIキー")) {
                    synthesisConnection.setRequestProperty(
                            "X-API-Key", API_KEY);
                }

                byte[] jsonBytes = audioQuery.toString()
                        .getBytes(StandardCharsets.UTF_8);

                try (java.io.OutputStream output =
                             synthesisConnection.getOutputStream()) {
                    output.write(jsonBytes);
                }

                int synthesisCode =
                        synthesisConnection.getResponseCode();

                if (synthesisCode < 200 || synthesisCode >= 300) {
                    throw new Exception(
                            "音声合成エラー：" + synthesisCode);
                }

                try (InputStream input =
                             synthesisConnection.getInputStream()) {
                    return readAllBytes(input);
                }

            } finally {
                synthesisConnection.disconnect();
            }

        } finally {
            queryConnection.disconnect();
        }
    }

    private byte[] readAllBytes(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int length;

        while ((length = input.read(buffer)) != -1) {
            output.write(buffer, 0, length);
        }

        return output.toByteArray();
    }

    // WAV音声を再生
    private void playVoicevoxAudio(File file) {

        releaseMediaPlayer();

        audioFile = file;

        try {
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(file.getAbsolutePath());

            mediaPlayer.setOnPreparedListener(mp -> {
                if (!isFinishing()) {
                    mp.start();
                }
            });

            mediaPlayer.setOnCompletionListener(mp -> {
                releaseMediaPlayer();
                finishSpeaking();
            });

            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                releaseMediaPlayer();
                finishSpeaking();

                Toast.makeText(
                        this,
                        "音声の再生に失敗しました",
                        Toast.LENGTH_SHORT
                ).show();

                return true;
            });

            mediaPlayer.prepareAsync();

        } catch (Exception e) {
            releaseMediaPlayer();
            finishSpeaking();

            Toast.makeText(
                    this,
                    "音声再生エラー：" + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void releaseMediaPlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (Exception ignored) {
            }

            mediaPlayer.release();
            mediaPlayer = null;
        }

        if (audioFile != null) {
            audioFile.delete();
            audioFile = null;
        }
    }

    // 読み上げ終了後にマイクを再開
    private void finishSpeaking() {
        isSpeaking = false;

        if (isListening) {
            handler.removeCallbacks(restartListening);
            handler.postDelayed(restartListening, 700);
        }
    }

    private void pauseListeningForSpeech() {
        handler.removeCallbacks(restartListening);

        if (speechRecognizer != null && isRecognizing) {
            speechRecognizer.cancel();
        }

        isRecognizing = false;
    }

    private void stopVoicePlayback() {
        speakRequestId++;
        releaseMediaPlayer();
        finishSpeaking();
    }

    // -------------------------
    // 音声認識
    // -------------------------

    private void initializeSpeechRecognizer() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(
                    this,
                    "音声認識を利用できません",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (android.os.Build.VERSION.SDK_INT >= 31
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {

            speechRecognizer =
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(this);

        } else {
            speechRecognizer =
                    SpeechRecognizer.createSpeechRecognizer(this);
        }

        speechRecognizer.setRecognitionListener(new RecognitionListener() {

            @Override
            public void onReadyForSpeech(Bundle params) {
                isRecognizing = true;
                voiceButton.setText("音声待機中（停止）");
            }

            @Override
            public void onBeginningOfSpeech() {
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                isRecognizing = false;
            }

            @Override
            public void onError(int error) {
                isRecognizing = false;

                if (!isListening || isSpeaking) return;

                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                        || error == SpeechRecognizer.ERROR_CLIENT) {
                    stopVoiceRecognition();
                    return;
                }

                handler.removeCallbacks(restartListening);
                handler.postDelayed(restartListening, 1000);
            }

            @Override
            public void onResults(Bundle results) {
                isRecognizing = false;

                ArrayList<String> matches =
                        results.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION);

                if (matches != null && !matches.isEmpty()) {
                    processVoiceCommand(matches.get(0));
                }

                if (isListening && !isSpeaking) {
                    handler.removeCallbacks(restartListening);
                    handler.postDelayed(restartListening, 700);
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    private void checkPermissionAndStart() {

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    100
            );

        } else {
            startVoiceRecognition();
        }
    }

    private void startVoiceRecognition() {

        if (speechRecognizer == null) {
            initializeSpeechRecognizer();
        }

        if (speechRecognizer == null) return;

        isListening = true;
        voiceButton.setText("音声待機中（停止）");

        startListening();
    }

    private void startListening() {

        if (!isListening || isSpeaking
                || speechRecognizer == null || isRecognizing) {
            return;
        }

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                Locale.JAPAN.toLanguageTag());

        intent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                false);

        try {
            isRecognizing = true;
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            isRecognizing = false;
            handler.postDelayed(restartListening, 1000);
        }
    }

    private void stopVoiceRecognition() {

        isListening = false;
        isRecognizing = false;

        handler.removeCallbacks(restartListening);

        if (speechRecognizer != null) {
            speechRecognizer.cancel();
        }

        voiceButton.setText("音声操作開始");
    }

    // -------------------------
    // 音声コマンド
    // -------------------------

    private void processVoiceCommand(String command) {

        Toast.makeText(
                this,
                "認識：" + command,
                Toast.LENGTH_SHORT
        ).show();

        if (command.contains("次へ")
                || command.contains("進んで")) {

            nextStep();

        } else if (command.contains("戻って")
                || command.contains("戻る")
                || command.contains("前へ")) {

            backStep();

        } else if (command.contains("もう一度")
                || command.contains("読み上げて")
                || command.contains("読んで")) {

            readStep();

        } else if (command.contains("ストップ")
                || command.contains("停止")) {

            stopVoicePlayback();

        } else if (command.contains("最初から")) {

            currentStep = 0;
            showStep();
            readStep();

        } else {
            Toast.makeText(
                    this,
                    "コマンドを認識できませんでした",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    // -------------------------
    // 工程操作
    // -------------------------

    private void nextStep() {

        if (currentStep < steps.length - 1) {
            currentStep++;
            showStep();
            readStep();

        } else {
            Toast.makeText(
                    this,
                    "料理が完成しました！",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void backStep() {

        if (currentStep > 0) {
            currentStep--;
            showStep();
            readStep();
        }
    }

    private void showStep() {

        stepNumber.setText(
                "STEP " + (currentStep + 1)
                        + " / " + steps.length);

        stepTitle.setText(steps[currentStep][0]);
        stepDetail.setText(steps[currentStep][1]);
    }

    // -------------------------
    // 権限・終了処理
    // -------------------------

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == 100
                && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

            startVoiceRecognition();

        } else {
            Toast.makeText(
                    this,
                    "マイクの使用を許可してください",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    @Override
    protected void onDestroy() {

        stopVoiceRecognition();
        stopVoicePlayback();

        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }

        executor.shutdownNow();

        super.onDestroy();
    }
}

package com.example.gptvoicevoxapplication;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Locale;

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

    private TextToSpeech tts;
    private SpeechRecognizer speechRecognizer;

    private int currentStep = 0;

    private boolean isListening = false;
    private boolean isRecognizing = false;

    private final Handler handler = new Handler(Looper.getMainLooper());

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
        if (isListening && !isRecognizing) {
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

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.JAPANESE);
            }
        });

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
    }

    // 音声認識の初期設定
    private void initializeSpeechRecognizer() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this,
                    "音声認識を利用できません",
                    Toast.LENGTH_SHORT).show();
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

                if (!isListening) return;

                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                        || error == SpeechRecognizer.ERROR_CLIENT) {
                    stopVoiceRecognition();
                    return;
                }

                // 無音や聞き取り失敗の場合は再度待機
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
                    String command = matches.get(0);
                    processVoiceCommand(command);
                }

                handler.removeCallbacks(restartListening);
                handler.postDelayed(restartListening, 700);
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    // マイクの権限確認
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

    // 音声認識を開始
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

        if (!isListening || speechRecognizer == null
                || isRecognizing) return;

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "ja-JP");

        intent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                false);

        isRecognizing = true;
        speechRecognizer.startListening(intent);
    }

    // 音声認識を停止
    private void stopVoiceRecognition() {

        isListening = false;
        isRecognizing = false;

        handler.removeCallbacks(restartListening);

        if (speechRecognizer != null) {
            speechRecognizer.cancel();
        }

        voiceButton.setText("音声操作開始");
    }

    // 音声コマンドを判定
    private void processVoiceCommand(String command) {

        Toast.makeText(this,
                "認識：" + command,
                Toast.LENGTH_SHORT).show();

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

            if (tts != null) {
                tts.stop();
            }

        } else if (command.contains("最初から")) {

            currentStep = 0;
            showStep();
            readStep();

        } else {
            Toast.makeText(this,
                    "コマンドを認識できませんでした",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // 次の工程
    private void nextStep() {

        if (currentStep < steps.length - 1) {
            currentStep++;
            showStep();
            readStep();
        } else {
            Toast.makeText(this,
                    "料理が完成しました！",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // 前の工程
    private void backStep() {

        if (currentStep > 0) {
            currentStep--;
            showStep();
            readStep();
        }
    }

    // 工程表示
    private void showStep() {

        stepNumber.setText("STEP "
                + (currentStep + 1)
                + " / " + steps.length);

        stepTitle.setText(steps[currentStep][0]);
        stepDetail.setText(steps[currentStep][1]);
    }

    // 音声読み上げ（現在はAndroid TTS）
    private void readStep() {

        if (tts == null) return;

        String text = steps[currentStep][0] + "。"
                + steps[currentStep][1];

        tts.speak(text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "cooking");
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == 100
                && grant

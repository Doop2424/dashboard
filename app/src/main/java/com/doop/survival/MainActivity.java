package com.doop.survival;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** 앱 아이콘이나 위젯 윗부분을 누르면 열리는 전체 연습 화면. 앱에 들어 있는 페이지를 그대로 보여 준다. */
public class MainActivity extends Activity {
    private WebView web;
    private boolean asked;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        // 화면(페이지)이 위젯과 같은 내용과 녹음을 쓰도록 이어 준다
        web.addJavascriptInterface(new Bridge(getApplicationContext(), this), "Android");
        setContentView(web);
        // 앱을 열면 저장소의 최신 문제·카드를 바로 받아와 위젯에 반영한다
        final android.content.Context app = getApplicationContext();
        Content.schedule(app);
        new Thread(() -> {
            try {
                Content.sync(app);
                CardWidget.refresh(app);
            } catch (Exception ignored) {
            }
            runOnUiThread(this::offerUpdate);
        }).start();
        if (saved == null) {
            web.loadUrl("file:///android_asset/index.html");
        } else {
            web.restoreState(saved);
        }
    }

    /** 페이지에서 부르는 기능. 내용은 위젯과 같은 원본을 읽고, 소리는 앱에 든 녹음을 튼다. */
    static final class Bridge {
        private final android.content.Context app;
        private final MainActivity screen;

        Bridge(android.content.Context app, MainActivity screen) {
            this.app = app;
            this.screen = screen;
        }

        @android.webkit.JavascriptInterface
        public String talks() {
            return Content.load(app, "talks.json").toString();
        }

        /** 마이크로 영어를 듣고 들린 말을 페이지의 onHeard 로 돌려준다. */
        @android.webkit.JavascriptInterface
        public void listen() {
            screen.runOnUiThread(screen::startListening);
        }

        @android.webkit.JavascriptInterface
        public String cards() {
            return Content.load(app, "cards.json").toString();
        }

        @android.webkit.JavascriptInterface
        public String picks() {
            return Content.load(app, "picks.json").toString();
        }

        @android.webkit.JavascriptInterface
        public boolean canSay(String text) {
            return text != null && (Content.hasClip(app, Content.hash(text)) || Content.known(app, text));
        }

        /** 정답 진동을 고르고 한 번 울려 준다. 위젯도 같은 진동을 쓴다. */
        @android.webkit.JavascriptInterface
        public void hapticOk(int id) {
            Haptic.choose(app, id);
        }

        @android.webkit.JavascriptInterface
        public void haptic(int right) {
            Haptic.play(app, right == 1);
        }

        @android.webkit.JavascriptInterface
        public void say(String text) {
            if (text != null) CardWidget.speak(app, text);
        }
    }

    /** 새 버전이 있으면 한 번 물어본다. "받기"를 누르면 브라우저가 설치 파일을 내려받는다. */
    private void offerUpdate() {
        if (asked || isFinishing() || isDestroyed() || !Content.updateAvailable(this)) return;
        asked = true;
        new android.app.AlertDialog.Builder(this)
                .setTitle("새 버전이 있습니다")
                .setMessage("받기를 누르면 설치 파일을 내려받습니다. 받은 파일을 열어 설치하면 기록은 그대로 유지됩니다.")
                .setPositiveButton("받기", (d, w) -> {
                    try {
                        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(Content.APK_URL)));
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("나중에", null)
                .show();
    }

    private static final int REQ_SPEECH = 7;

    /** 폰의 음성 인식 창을 영어로 연다. 권한은 그 창이 직접 받는다. */
    private void startListening() {
        android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "영어로 말해 보세요");
        try {
            startActivityForResult(i, REQ_SPEECH);
        } catch (Exception e) {
            heard(null, "이 폰에서 음성 인식을 열지 못했습니다");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_SPEECH) return;
        java.util.ArrayList<String> got = data == null ? null
                : data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (result == RESULT_OK && got != null && !got.isEmpty()) heard(got, "");
        else heard(null, "소리가 들리지 않았습니다");
    }

    private void heard(java.util.List<String> alts, String error) {
        org.json.JSONArray a = new org.json.JSONArray();
        if (alts != null) for (String t : alts) a.put(t);
        web.evaluateJavascript("window.onHeard&&window.onHeard(" + a + "," + org.json.JSONObject.quote(error) + ")", null);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }
}

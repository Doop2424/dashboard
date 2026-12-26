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

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }
}

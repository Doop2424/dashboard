package com.doop.survival;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** 앱 아이콘이나 위젯 윗부분을 누르면 열리는 전체 연습 화면. 앱에 들어 있는 페이지를 그대로 보여 준다. */
public class MainActivity extends Activity {
    private WebView web;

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
        }).start();
        if (saved == null) {
            web.loadUrl("file:///android_asset/index.html");
        } else {
            web.restoreState(saved);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }
}

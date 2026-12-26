package com.doop.survival;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.SparseBooleanArray;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 위젯에 나올 상황을 고르는 작은 창. 맨 위 "전체"를 고르면 모든 상황이 나온다. */
public class SceneActivity extends Activity {
    private ListView list;
    private List<String> names;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setTitle(R.string.scene_title);
        // 자주 마주치는 상황(별이 많은 것)부터 보여 준다. names는 저장에 쓰는 이름, labels는 화면에 보이는 글.
        final Map<String, Integer> star = CardWidget.sceneStars(this);
        List<String> scenes = CardWidget.scenes(this);
        Collections.sort(scenes, (x, y) -> Integer.compare(
                star.get(y) == null ? 0 : star.get(y), star.get(x) == null ? 0 : star.get(x)));
        names = new ArrayList<>();
        names.add("");
        names.addAll(scenes);
        List<String> labels = new ArrayList<>();
        labels.add("전체 (모든 상황)");
        for (String sc : scenes) {
            String st = CardWidget.stars(star.get(sc) == null ? 0 : star.get(sc));
            labels.add(st.isEmpty() ? sc : sc + "  " + st);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad / 2, pad, pad / 2);

        list = new ListView(this);
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_multiple_choice, labels));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button ok = new Button(this);
        ok.setText("이 상황으로 보기");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        root.addView(ok, lp);
        setContentView(root);

        SharedPreferences p = getSharedPreferences("widget", Context.MODE_PRIVATE);
        Set<String> chosen = p.getStringSet("scenes", null);
        boolean any = false;
        if (chosen != null) {
            for (int i = 1; i < names.size(); i++) {
                if (chosen.contains(names.get(i))) {
                    list.setItemChecked(i, true);
                    any = true;
                }
            }
        }
        if (!any) list.setItemChecked(0, true);

        // "전체"와 개별 상황은 함께 켜지지 않게 한다
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position == 0) {
                for (int i = 1; i < names.size(); i++) list.setItemChecked(i, false);
                list.setItemChecked(0, true);
            } else {
                list.setItemChecked(0, false);
                if (list.getCheckedItemCount() == 0) list.setItemChecked(0, true);
            }
        });
        ok.setOnClickListener(v -> save());
    }

    private void save() {
        Set<String> chosen = new HashSet<>();
        SparseBooleanArray on = list.getCheckedItemPositions();
        if (!on.get(0)) {
            for (int i = 1; i < names.size(); i++) {
                if (on.get(i)) chosen.add(names.get(i));
            }
        }
        // 상황을 바꾸면 하던 세트를 버리고 그 상황으로 새 세트를 짠다
        getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
                .putStringSet("scenes", chosen)
                .remove("set_p")
                .remove("set_c")
                .putInt("chosen", -1)
                .putBoolean("shown", false)
                .apply();
        CardWidget.refresh(getApplicationContext());
        finish();
    }
}

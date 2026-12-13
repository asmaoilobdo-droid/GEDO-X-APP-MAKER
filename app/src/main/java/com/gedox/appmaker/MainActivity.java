package com.gedox.appmaker;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 101;
    private static final int PICK_FOLDER = 102;
    private TextView selectedInfo;
    private Uri selectedUri;

    private final int GREEN = Color.rgb(35, 150, 115);
    private final int DARK = Color.rgb(35, 45, 42);
    private final int LIGHT = Color.rgb(239, 243, 241);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(20), dp(22), dp(28));
        scroll.addView(page);

        TextView top = new TextView(this);
        top.setText("GEDO X APP MAKER");
        top.setTextColor(Color.WHITE);
        top.setTextSize(19);
        top.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        top.setPadding(dp(18), 0, dp(18), 0);
        top.setBackgroundColor(DARK);
        page.addView(top, new LinearLayout.LayoutParams(-1, dp(58)));

        TextView heading = new TextView(this);
        heading.setText("صانع تطبيقات أندرويد");
        heading.setTextColor(Color.BLACK);
        heading.setTextSize(26);
        heading.setGravity(Gravity.RIGHT);
        heading.setPadding(0, dp(25), 0, dp(6));
        page.addView(heading);

        TextView subtitle = new TextView(this);
        subtitle.setText("حوّل ملفاتك ومشاريعك إلى تطبيق Android");
        subtitle.setTextColor(Color.DKGRAY);
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.RIGHT);
        page.addView(subtitle);

        addSpace(page, 22);
        addButton(page, "١. اختيار ملف أو مجموعة ملفات", v -> pickFiles());
        addSpace(page, 12);
        addButton(page, "٢. اختيار مجلد مشروع كامل", v -> pickFolder());

        selectedInfo = new TextView(this);
        selectedInfo.setText("لم يتم اختيار أي ملفات بعد");
        selectedInfo.setTextColor(DARK);
        selectedInfo.setTextSize(14);
        selectedInfo.setGravity(Gravity.RIGHT);
        selectedInfo.setPadding(0, dp(18), 0, dp(18));
        page.addView(selectedInfo);

        addLabel(page, "اسم التطبيق");
        EditText appName = new EditText(this);
        appName.setSingleLine(true);
        appName.setHint("مثال: تطبيقي");
        appName.setText("تطبيقي");
        appName.setTextDirection(View.TEXT_DIRECTION_RTL);
        page.addView(appName, matchWrap());

        addSpace(page, 12);
        addLabel(page, "اسم الحزمة (Package Name)");
        EditText packageName = new EditText(this);
        packageName.setSingleLine(true);
        packageName.setHint("com.example.myapp");
        packageName.setText("com.gedox.myapp");
        packageName.setTextDirection(View.TEXT_DIRECTION_LTR);
        page.addView(packageName, matchWrap());

        addSpace(page, 22);
        Button build = makeButton("٣. تجهيز التطبيق");
        build.setOnClickListener(v -> Toast.makeText(this,
                "الواجهة جاهزة. الخطوة التالية هي ربط محرك إنشاء APK.",
                Toast.LENGTH_LONG).show());
        page.addView(build, matchWrap());

        addSpace(page, 12);
        TextView note = new TextView(this);
        note.setText("ملاحظة: هذه نسخة الواجهة الأولى. اختيار الملفات يعمل، وسيُضاف محرك إنشاء APK في المرحلة التالية.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(13);
        note.setGravity(Gravity.RIGHT);
        page.addView(note);

        setContentView(scroll);
    }

    private void pickFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_FILE);
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent, PICK_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;

        if (requestCode == PICK_FOLDER && data.getData() != null) {
            selectedUri = data.getData();
            getContentResolver().takePersistableUriPermission(selectedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            selectedInfo.setText("تم اختيار مجلد المشروع بنجاح");
            Toast.makeText(this, "تم اختيار المجلد", Toast.LENGTH_SHORT).show();
        } else if (requestCode == PICK_FILE) {
            int count = data.getClipData() != null ? data.getClipData().getItemCount() : 1;
            if (data.getData() != null) selectedUri = data.getData();
            selectedInfo.setText("تم اختيار " + count + " ملف/ملفات");
            Toast.makeText(this, "تم اختيار الملفات", Toast.LENGTH_SHORT).show();
        }
    }

    private void addLabel(LinearLayout parent, String value) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextColor(DARK);
        label.setTextSize(15);
        label.setGravity(Gravity.RIGHT);
        parent.addView(label);
    }

    private void addButton(LinearLayout parent, String text, View.OnClickListener click) {
        Button button = makeButton(text);
        button.setOnClickListener(click);
        parent.addView(button, matchWrap());
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(DARK);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(LIGHT));
        b.setOnClickListener(null);
        return b;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(-1, dp(54));
    }

    private void addSpace(LinearLayout parent, int height) {
        View space = new View(this);
        parent.addView(space, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}

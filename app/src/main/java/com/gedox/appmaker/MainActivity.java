package com.gedox.appmaker;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 101;
    private static final int SAVE_APK = 103;
    private static final String SERVER = "https://gedo-x-app-maker-api.onrender.com";

    private Uri selectedUri;
    private TextView selectedInfo, statusInfo;
    private Button buildButton;
    private byte[] apkData;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final int GREEN = Color.rgb(35,150,115);
    private final int DARK = Color.rgb(35,45,42);
    private final int LIGHT = Color.rgb(239,243,241);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22),dp(20),dp(22),dp(28));
        scroll.addView(page);

        TextView top = new TextView(this);
        top.setText("GEDO X APP MAKER");
        top.setTextColor(Color.WHITE);
        top.setTextSize(19);
        top.setGravity(Gravity.CENTER);
        top.setBackgroundColor(DARK);
        page.addView(top,new LinearLayout.LayoutParams(-1,dp(58)));

        TextView heading = new TextView(this);
        heading.setText("صانع تطبيقات أندرويد");
        heading.setTextColor(Color.BLACK);
        heading.setTextSize(25);
        heading.setGravity(Gravity.RIGHT);
        heading.setPadding(0,dp(25),0,dp(8));
        page.addView(heading);

        TextView subtitle = new TextView(this);
        subtitle.setText("ارفع مشروع Android وحوّله إلى APK");
        subtitle.setTextColor(Color.DKGRAY);
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.RIGHT);
        page.addView(subtitle);

        space(page,22);

        addButton(page,"١. اختيار مشروع ZIP",v -> pickProject());

        selectedInfo = label(page,"لم يتم اختيار مشروع بعد");

        space(page,15);

        buildButton = makeButton("٢. ابدأ بناء APK");
        buildButton.setOnClickListener(v -> startBuild());
        page.addView(buildButton,params());

        space(page,18);

        statusInfo = label(page,"حالة البناء: في انتظار اختيار المشروع");

        TextView note = new TextView(this);
        note.setText("ملاحظة: اختر ملف ZIP يحتوي على مشروع Android كامل، ويشمل ملف settings.gradle أو settings.gradle.kts.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(13);
        note.setGravity(Gravity.RIGHT);
        note.setPadding(0,dp(20),0,0);
        page.addView(note);

        setContentView(scroll);
    }

    private void pickProject() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent,PICK_FILE);
    }

    private void startBuild() {
        if(selectedUri == null) {
            toast("اختَر ملف ZIP أولاً");
            return;
        }

        buildButton.setEnabled(false);
        status("جاري رفع المشروع...");
        executor.execute(() -> uploadAndBuild());
    }

    private void uploadAndBuild() {
        try {
            String boundary = "GEDO" + UUID.randomUUID().toString().replace("-","");
            HttpURLConnection conn = (HttpURLConnection)
                    new URL(SERVER + "/api/build").openConnection();

            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(120000);
            conn.setRequestProperty("Content-Type",
                    "multipart/form-data; boundary=" + boundary);

            OutputStream out = conn.getOutputStream();
            String header = "--" + boundary + "\r\n" +
                    "Content-Disposition: form-data; name=\"files\"; filename=\"project.zip\"\r\n" +
                    "Content-Type: application/zip\r\n\r\n";

            out.write(header.getBytes("UTF-8"));

            InputStream in = getContentResolver().openInputStream(selectedUri);
            if(in == null) throw new Exception("تعذر قراءة الملف");

            byte[] buffer = new byte[8192];
            int count;
            long total = 0;

            while((count = in.read(buffer)) != -1) {
                total += count;
                if(total > 50L * 1024 * 1024)
                    throw new Exception("حجم الملف أكبر من 50 ميجابايت");
                out.write(buffer,0,count);
            }

            in.close();
            out.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
            out.flush();
            out.close();

            String response = readResponse(conn);
            if(conn.getResponseCode() < 200 || conn.getResponseCode() >= 300)
                throw new Exception(response);

            JSONObject json = new JSONObject(response);
            if(!json.optBoolean("success"))
                throw new Exception(json.optString("error","فشل رفع المشروع"));

            String statusUrl = json.getString("statusUrl");
            updateStatus("تم رفع المشروع. جاري بدء البناء...");

            for(int i=0;i<180;i++) {
                Thread.sleep(5000);

                JSONObject state = getJson(SERVER + statusUrl);
                String status = state.optString("status");

                if("success".equals(status)) {
                    updateStatus("اكتمل البناء. جاري تنزيل APK...");
                    String download = state.getString("downloadUrl");
                    downloadApk(download);
                    return;
                }

                if("failed".equals(status)) {
                    throw new Exception("فشل البناء. راجع سجل GitHub Actions: " +
                            state.optString("actionsUrl"));
                }

                updateStatus("حالة البناء: " + status + " ...");
            }

            throw new Exception("انتهى وقت الانتظار. راجع حالة البناء في GitHub.");

        } catch(Exception e) {
            updateStatus("حدث خطأ: " + e.getMessage());
        } finally {
            runOnUiThread(() -> buildButton.setEnabled(true));
        }
    }

    private JSONObject getJson(String address) throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                new URL(address).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(30000);
        String response = readResponse(conn);
        if(conn.getResponseCode() != 200)
            throw new Exception(response);
        return new JSONObject(response);
    }

    private void downloadApk(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                new URL(SERVER + path).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(120000);

        if(conn.getResponseCode() != 200)
            throw new Exception("تعذر تنزيل ملف البناء");

        ZipInputStream zip = new ZipInputStream(conn.getInputStream());
        ZipEntry entry;

        while((entry = zip.getNextEntry()) != null) {
            if(!entry.isDirectory() && entry.getName().toLowerCase().endsWith(".apk")) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while((n = zip.read(buffer)) != -1) bytes.write(buffer,0,n);
                apkData = bytes.toByteArray();
                break;
            }
        }

        zip.close();

        if(apkData == null)
            throw new Exception("لم يتم العثور على APK داخل ملف البناء");

        runOnUiThread(() -> {
            updateStatus("تم البناء بنجاح. اختر مكان حفظ APK.");
            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            save.setType("application/vnd.android.package-archive");
            save.putExtra(Intent.EXTRA_TITLE,"GEDO-X-APP.apk");
            save.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(save,SAVE_APK);
        });
    }

    private String readResponse(HttpURLConnection conn) throws Exception {
        InputStream stream = conn.getResponseCode() >= 400
                ? conn.getErrorStream() : conn.getInputStream();

        if(stream == null) return "";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while((n=stream.read(buffer))!=-1) bytes.write(buffer,0,n);
        stream.close();
        return bytes.toString("UTF-8");
    }

    @Override
    protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);

        if(resultCode != RESULT_OK || data == null) return;

        if(requestCode == PICK_FILE) {
            selectedUri = data.getData();
            String name = selectedUri.getLastPathSegment();
            selectedInfo.setText("تم اختيار الملف: " + name);
            status("جاهز لبدء البناء");
        }

        if(requestCode == SAVE_APK && data.getData() != null) {
            Uri destination = data.getData();
            executor.execute(() -> {
                try {
                    OutputStream out = getContentResolver().openOutputStream(destination);
                    if(out == null) throw new Exception("تعذر فتح مكان الحفظ");
                    out.write(apkData);
                    out.close();
                    updateStatus("تم حفظ APK بنجاح.");
                } catch(Exception e) {
                    updateStatus("خطأ في حفظ APK: " + e.getMessage());
                }
            });
        }
    }

    private void status(String value) {
        runOnUiThread(() -> statusInfo.setText(value));
    }

    private void updateStatus(String value) {
        status(value);
    }

    private TextView label(LinearLayout parent,String value) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(DARK);
        t.setTextSize(14);
        t.setGravity(Gravity.RIGHT);
        t.setPadding(0,dp(15),0,dp(15));
        parent.addView(t);
        return t;
    }

    private void addButton(LinearLayout parent,String text,View.OnClickListener click) {
        Button b = makeButton(text);
        b.setOnClickListener(click);
        parent.addView(b,params());
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(DARK);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(LIGHT));
        return b;
    }

    private LinearLayout.LayoutParams params() {
        return new LinearLayout.LayoutParams(-1,dp(54));
    }

    private void space(LinearLayout parent,int height) {
        View v = new View(this);
        parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String value) {
        Toast.makeText(this,value,Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}

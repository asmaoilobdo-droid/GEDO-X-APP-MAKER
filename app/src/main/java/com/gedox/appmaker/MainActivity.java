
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
import java.util.zip.ZipOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.database.Cursor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 101;
    private static final int PICK_FOLDER = 102;
    private static final int SAVE_APK = 103;
    private static final String SERVER =
            "https://gedo-x-app-maker-api.onrender.com";

    private Uri selectedUri;
    private boolean folderSelected = false;

    private TextView selectedInfo, statusInfo;
    private Button buildButton;
    private byte[] apkData;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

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
        subtitle.setText("اختر مشروع Android وحوّله إلى APK");
        subtitle.setTextColor(Color.DKGRAY);
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.RIGHT);
        page.addView(subtitle);

        space(page,22);

        addButton(page,"١. اختيار ملف مشروع ZIP",
                v -> pickProject());

        space(page,10);

        addButton(page,"٢. اختيار مجلد مشروع Android",
                v -> pickFolder());

        selectedInfo = label(page,"لم يتم اختيار مشروع بعد");

        space(page,15);

        buildButton = makeButton("٣. ابدأ بناء APK");
        buildButton.setOnClickListener(v -> startBuild());
        page.addView(buildButton,params());

        space(page,18);

        statusInfo = label(page,
                "حالة البناء: في انتظار اختيار المشروع");

        TextView note = new TextView(this);
        note.setText(
                "يمكنك اختيار ZIP جاهز أو مجلد مشروع Android كامل. " +
                "سيتم ضغط المجلد تلقائياً قبل رفعه.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(13);
        note.setGravity(Gravity.RIGHT);
        note.setPadding(0,dp(20),0,0);
        page.addView(note);

        setContentView(scroll);
    }

    private void pickProject() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("application/zip");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent,PICK_FILE);
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent,PICK_FOLDER);
    }

    private void startBuild() {
        if(selectedUri == null) {
            toast("اختَر مشروع ZIP أو مجلداً أولاً");
            return;
        }

        buildButton.setEnabled(false);
        status("جاري تجهيز المشروع...");
        executor.execute(() -> uploadAndBuild());
    }

    private File prepareProject() throws Exception {
        if(!folderSelected) {
            File zip = File.createTempFile(
                    "gedo-project-", ".zip", getCacheDir());

            try(InputStream in =
                    getContentResolver().openInputStream(selectedUri);
                OutputStream out = new FileOutputStream(zip)) {

                if(in == null)
                    throw new Exception("تعذر قراءة ملف ZIP");

                copyLimited(in,out);
            }

            return zip;
        }

        File zip = File.createTempFile(
                "gedo-folder-", ".zip", getCacheDir());

        int[] count = {0};
        long[] total = {0};

        try(ZipOutputStream out =
                new ZipOutputStream(new BufferedOutputStream(
                        new FileOutputStream(zip)))) {

            String root = DocumentsContract.getTreeDocumentId(selectedUri);

            addFolderToZip(selectedUri,root,"",out,count,total);
        }

        if(count[0] == 0)
            throw new Exception("المجلد فارغ أو لا يحتوي ملفات");

        return zip;
    }

    private void addFolderToZip(
            Uri tree,
            String documentId,
            String relative,
            ZipOutputStream out,
            int[] count,
            long[] total) throws Exception {

        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree,documentId);

        String[] columns = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try(Cursor cursor = getContentResolver().query(
                children,columns,null,null,null)) {

            if(cursor == null)
                throw new Exception("تعذر قراءة محتويات المجلد");

            while(cursor.moveToNext()) {
                String id = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);

                if(name == null || name.contains("/") ||
                        name.contains("\\") || name.equals(".") ||
                        name.equals(".."))
                    continue;

                String path = relative.isEmpty()
                        ? name : relative + "/" + name;

                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    addFolderToZip(tree,id,path,out,count,total);
                } else {
                    Uri fileUri =
                            DocumentsContract.buildDocumentUriUsingTree(
                                    tree,id);

                    try(InputStream in =
                            getContentResolver().openInputStream(fileUri)) {

                        if(in == null)
                            throw new Exception(
                                    "تعذر قراءة الملف: " + path);

                        out.putNextEntry(new ZipEntry(path));
                        byte[] buffer = new byte[8192];
                        int n;

                        while((n=in.read(buffer))!=-1) {
                            total[0] += n;

                            if(total[0] > 50L * 1024 * 1024)
                                throw new Exception(
                                        "حجم المشروع أكبر من 50 ميجابايت");

                            out.write(buffer,0,n);
                        }

                        out.closeEntry();
                        count[0]++;
                    }
                }
            }
        }
    }

    private void copyLimited(InputStream in,OutputStream out)
            throws Exception {

        byte[] buffer = new byte[8192];
        int n;
        long total = 0;

        while((n=in.read(buffer))!=-1) {
            total += n;

            if(total > 50L * 1024 * 1024)
                throw new Exception(
                        "حجم المشروع أكبر من 50 ميجابايت");

            out.write(buffer,0,n);
        }
    }

    private void uploadAndBuild() {
        File projectZip = null;

        try {
            updateStatus("جاري تجهيز ZIP...");

            projectZip = prepareProject();

            updateStatus("جاري رفع المشروع إلى السيرفر...");

            String boundary = "GEDO" +
                    UUID.randomUUID().toString().replace("-","");

            HttpURLConnection conn = (HttpURLConnection)
                    new URL(SERVER + "/api/build").openConnection();

            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(120000);
            conn.setRequestProperty("Content-Type",
                    "multipart/form-data; boundary=" + boundary);

            try(OutputStream out = conn.getOutputStream()) {
                String header =
                        "--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; " +
                        "name=\"files\"; filename=\"project.zip\"\r\n" +
                        "Content-Type: application/zip\r\n\r\n";

                out.write(header.getBytes("UTF-8"));

                try(InputStream in = new FileInputStream(projectZip)) {
                    copyLimited(in,out);
                }

                out.write(("\r\n--" + boundary +
                        "--\r\n").getBytes("UTF-8"));
            }

            String response = readResponse(conn);

            if(conn.getResponseCode() < 200 ||
                    conn.getResponseCode() >= 300)
                throw new Exception(response);

            JSONObject json = new JSONObject(response);

            if(!json.optBoolean("success"))
                throw new Exception(
                        json.optString("error","فشل رفع المشروع"));

            String statusUrl = json.getString("statusUrl");

            updateStatus("تم رفع المشروع. جاري البناء...");

            for(int i=0;i<180;i++) {
                Thread.sleep(5000);

                JSONObject state = getJson(SERVER + statusUrl);
                String stateStatus = state.optString("status");

                if("success".equals(stateStatus)) {
                    updateStatus("اكتمل البناء. جاري تنزيل APK...");
                    downloadApk(state.getString("downloadUrl"));
                    return;
                }

                if("failed".equals(stateStatus)) {
                    throw new Exception(
                            "فشل البناء. راجع GitHub Actions: " +
                            state.optString("actionsUrl"));
                }

                updateStatus("حالة البناء: " + stateStatus);
            }

            throw new Exception(
                    "انتهى وقت الانتظار. راجع GitHub Actions.");

        } catch(Exception e) {
            updateStatus("حدث خطأ: " + e.getMessage());
        } finally {
            if(projectZip != null)
                projectZip.delete();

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

        apkData = null;

        try(ZipInputStream zip =
                new ZipInputStream(conn.getInputStream())) {

            ZipEntry entry;

            while((entry = zip.getNextEntry()) != null) {
                if(!entry.isDirectory() &&
                        entry.getName().toLowerCase().endsWith(".apk")) {

                    ByteArrayOutputStream bytes =
                            new ByteArrayOutputStream();

                    byte[] buffer = new byte[8192];
                    int n;

                    while((n=zip.read(buffer))!=-1)
                        bytes.write(buffer,0,n);

                    apkData = bytes.toByteArray();
                    break;
                }
            }
        }

        if(apkData == null)
            throw new Exception(
                    "لم يتم العثور على APK داخل ملف البناء");

        runOnUiThread(() -> {
            updateStatus("تم البناء بنجاح. اختر مكان حفظ APK.");

            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            save.setType("application/vnd.android.package-archive");
            save.putExtra(Intent.EXTRA_TITLE,"GEDO-X-APP.apk");
            save.addCategory(Intent.CATEGORY_OPENABLE);

            startActivityForResult(save,SAVE_APK);
        });
    }

    private String readResponse(HttpURLConnection conn)
            throws Exception {

        InputStream stream = conn.getResponseCode() >= 400
                ? conn.getErrorStream() : conn.getInputStream();

        if(stream == null) return "";

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        byte[] buffer = new byte[4096];
        int n;

        while((n=stream.read(buffer))!=-1)
            bytes.write(buffer,0,n);

        stream.close();
        return bytes.toString("UTF-8");
    }

    @Override
    protected void onActivityResult(
            int requestCode,int resultCode,Intent data) {

        super.onActivityResult(requestCode,resultCode,data);

        if(resultCode != RESULT_OK || data == null)
            return;

        if(requestCode == PICK_FILE) {
            selectedUri = data.getData();
            folderSelected = false;

            if(selectedUri != null) {
                selectedInfo.setText(
                        "تم اختيار ملف ZIP: " + getFileName(selectedUri));
                status("جاهز لبدء البناء");
            }
        }

        if(requestCode == PICK_FOLDER) {
            selectedUri = data.getData();
            folderSelected = true;

            if(selectedUri != null) {
                getContentResolver().takePersistableUriPermission(
                        selectedUri,
                        data.getFlags() &
                        (Intent.FLAG_GRANT_READ_URI_PERMISSION |
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION));

                selectedInfo.setText(
                        "تم اختيار مجلد المشروع بنجاح");
                status("جاهز لضغط المجلد وبدء البناء");
            }
        }

        if(requestCode == SAVE_APK && data.getData() != null) {
            Uri destination = data.getData();

            executor.execute(() -> {
                try {
                    OutputStream out =
                            getContentResolver().openOutputStream(destination);

                    if(out == null)
                        throw new Exception("تعذر فتح مكان الحفظ");

                    out.write(apkData);
                    out.close();

                    updateStatus("تم حفظ APK بنجاح.");
                } catch(Exception e) {
                    updateStatus(
                            "خطأ في حفظ APK: " + e.getMessage());
                }
            });
        }
    }

    private String getFileName(Uri uri) {
        String result = "project.zip";

        try(Cursor cursor = getContentResolver().query(
                uri,null,null,null,null)) {

            if(cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME);

                if(index >= 0)
                    result = cursor.getString(index);
            }
        } catch(Exception ignored) {}

        return result;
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

    private void addButton(
            LinearLayout parent,String text,View.OnClickListener click) {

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
        parent.addView(v,
                new LinearLayout.LayoutParams(1,dp(height)));
    }

    private int dp(int value) {
        return (int)(value *
                getResources().getDisplayMetrics().density + 0.5f);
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

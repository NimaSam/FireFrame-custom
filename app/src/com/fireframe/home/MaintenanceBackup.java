package com.fireframe.home;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Explicit, local maintenance operations. No polling, update downloads or additional service. */
final class MaintenanceBackup {
    static final Uri CONNECT = Uri.parse("content://org.imdtv.iptvtv.fireframe.maintenance");
    static final int LIMIT = 12_000_000;
    static final String PREFIX = "fireframe-maintenance-";
    static final class Entry {
        final Uri uri; final String name;
        Entry(Uri uri,String name){this.uri=uri;this.name=name;}
        public String toString(){return name;}
    }
    static boolean transientKey(String key) { return key.equals(Safe.CRASHES) || key.equals(Safe.SAFE_UNTIL) || key.startsWith("update_") || key.startsWith("sportsReturn") || key.startsWith("reminder_"); }
    static String version(Context c,String pkg) {
        try{return c.getPackageManager().getPackageInfo(pkg,0).versionName;}catch(Exception e){return "Not installed";}
    }
    static Bundle connect(Context c,String method,String json)throws Exception {
        Bundle args=new Bundle(); if(json!=null)args.putString("json",json);
        Bundle answer=c.getContentResolver().call(CONNECT,method,null,args);
        if(answer==null || !answer.getBoolean("ok")) throw new IOException(answer==null ? "Update IMD TV Connect to enable maintenance" : answer.getString("error","Connect maintenance failed"));
        return answer;
    }
    static boolean hasConnect(Context c){return !version(c,ImdConnect.PACKAGE).equals("Not installed");}
    static JSONObject preferences(Map<String,?> values)throws Exception {
        JSONObject out=new JSONObject();
        for(Map.Entry<String,?> entry:values.entrySet()) {
            String key=entry.getKey();if(transientKey(key))continue;
            Object v=entry.getValue(); String type;
            if(v instanceof String)type="string";
            else if(v instanceof Boolean)type="boolean";
            else if(v instanceof Integer)type="integer";
            else if(v instanceof Long)type="long";
            else if(v instanceof Float)type="float";
            else if(v instanceof Set){type="strings";v=new JSONArray((Set<?>)v);}
            else throw new IOException("Unsupported preference type");
            out.put(key,new JSONObject().put("type",type).put("value",v));
        }
        return out;
    }
    static Map<String,Object> decodePreferences(JSONObject json)throws Exception {
        if(json.length()>1500)throw new IOException("Too many settings");
        Map<String,Object> values=new HashMap<>();Iterator<String> keys=json.keys();
        while(keys.hasNext()) {
            String key=keys.next();if(key.length()>200 || transientKey(key))throw new IOException("Unsupported setting key");
            JSONObject row=json.getJSONObject(key);String type=row.getString("type");Object value=row.get("value");
            switch(type) {
                case "string": if(!(value instanceof String)||((String)value).length()>200_000)throw new IOException("Invalid text setting");break;
                case "boolean":if(!(value instanceof Boolean))throw new IOException("Invalid switch setting");break;
                case "integer": if(!(value instanceof Number) || ((Number)value).doubleValue()!=((Number)value).intValue())throw new IOException("Invalid integer setting");value=((Number)value).intValue();break;
                case "long": if(!(value instanceof Long) && !(value instanceof Integer))throw new IOException("Invalid numeric setting");value=((Number)value).longValue();break;
                case "float":if(!(value instanceof Number) || (Float.isNaN(((Number)value).floatValue()) || Float.isInfinite(((Number)value).floatValue())))throw new IOException("Invalid numeric setting");value=((Number)value).floatValue();break;
                case "strings":
                    if(!(value instanceof JSONArray) || ((JSONArray)value).length()>1500)throw new IOException("Invalid app selection");
                    Set<String> set=new HashSet<>();JSONArray a=(JSONArray)value;
                    for(int i=0;i<a.length();i++){Object item=a.get(i);if(!(item instanceof String)||((String)item).length()>2000)throw new IOException("Invalid selection");set.add((String)item);}value=set;break;
                default:throw new IOException("Unsupported setting type");
            }
            values.put(key,value);
        }
        return values;
    }
    static JSONObject capture(Context c)throws Exception {
        JSONObject root=new JSONObject().put("format","FireFrame maintenance").put("schema",1).put("createdAt",System.currentTimeMillis())
                .put("fireframeVersion",version(c,c.getPackageName())).put("connectVersion",version(c,ImdConnect.PACKAGE))
                .put("preferences",preferences(c.getSharedPreferences("fireframe",0).getAll()));
        File photo=new File(c.getExternalFilesDir(null),"wallpaper.jpg");
        if(photo.isFile()) {try(InputStream in=new FileInputStream(photo)){root.put("wallpaper",Base64.encodeToString(read(in,5_000_000),Base64.NO_WRAP));}}
        if(hasConnect(c))root.put("connect",new JSONObject(connect(c,"export",null).getString("json")));
        return root;
    }
    static void validate(JSONObject root)throws Exception {
        if(!root.getString("format").equals("FireFrame maintenance") || root.getInt("schema")!=1)throw new IOException("Unsupported backup format");
        if(root.getLong("createdAt")<=0)throw new IOException("Invalid backup date");
        decodePreferences(root.getJSONObject("preferences"));
        if(root.has("wallpaper")) {
            if(root.getString("wallpaper").length()>6_700_000)throw new IOException("Wallpaper too large");
            byte[] data=Base64.decode(root.getString("wallpaper"),Base64.DEFAULT);
            if(data.length>5_000_000)throw new IOException("Wallpaper too large");
            android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,bounds);
            if(bounds.outWidth<=0||bounds.outHeight<=0||(long)bounds.outWidth*bounds.outHeight>40_000_000)throw new IOException("Invalid wallpaper");
        }
        if(root.has("connect") && !(root.get("connect") instanceof JSONObject))throw new IOException("Invalid Connect backup");
    }
    static byte[] read(InputStream in,int limit)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];
        for(int n;(n=in.read(b))!=-1;){if(out.size()+n>limit)throw new IOException("Backup too large");out.write(b,0,n);}return out.toByteArray();
    }
    static JSONObject read(Context c,Entry entry)throws Exception {
        try(InputStream in=c.getContentResolver().openInputStream(entry.uri)) {
            if(in==null)throw new IOException("Backup cannot be opened");
            JSONObject data=new JSONObject(new String(read(in,LIMIT),"UTF-8"));validate(data);return data;
        }
    }
    static Entry save(Context c,JSONObject data,boolean recovery)throws Exception {
        byte[] bytes=data.toString(2).getBytes("UTF-8");if(bytes.length>LIMIT)throw new IOException("Backup too large");
        String name=PREFIX+new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.ROOT).format(new Date())+(recovery?"-recovery":"")+".json";
        Uri uri;
        if(Build.VERSION.SDK_INT>=29) {
            ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.MIME_TYPE,"application/json");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/FireFrame");values.put(MediaStore.MediaColumns.IS_PENDING,1);
            uri=c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("Cannot create backup");
            try {
                try(OutputStream out=c.getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Cannot write backup");out.write(bytes);}
                ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);c.getContentResolver().update(uri,done,null,null);
            }catch(Exception e){c.getContentResolver().delete(uri,null,null);throw e;}
        } else {
            File dir=folder();if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Downloads folder unavailable");
            File path=new File(dir,name);AtomicFile atomic=new AtomicFile(path);FileOutputStream stream=null;
            try{stream=atomic.startWrite();stream.write(bytes);atomic.finishWrite(stream);}catch(Exception e){if(stream!=null)atomic.failWrite(stream);throw e;}
            uri=Uri.fromFile(path);
        }
        if(!recovery)c.getSharedPreferences("maintenance",0).edit().putLong("lastBackup",System.currentTimeMillis()).putString("lastBackupName",name).apply();
        return new Entry(uri,name);
    }
    @SuppressWarnings("deprecation") static File folder(){return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"FireFrame");}
    static List<Entry> list(Context c)throws Exception {
        List<Entry> out=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=29) {
            try(Cursor cursor=c.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,new String[]{"_id","_display_name"},"_display_name LIKE ? AND relative_path = ?",new String[]{PREFIX+"%.json","Download/FireFrame/"},"_display_name DESC")) {
                if(cursor!=null)while(cursor.moveToNext())out.add(new Entry(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cursor.getLong(0)),cursor.getString(1)));
            }
        }else {File[] files=folder().listFiles();if(files!=null)for(File f:files)if(f.isFile()&&f.getName().startsWith(PREFIX)&&f.getName().endsWith(".json"))out.add(new Entry(Uri.fromFile(f),f.getName()));}
        out.sort((a,b)->b.name.compareTo(a.name));return out;
    }
    static void applyPreferences(Context c,Map<String,Object> values)throws Exception {
        SharedPreferences.Editor edit=c.getSharedPreferences("fireframe",0).edit().clear();
        for(Map.Entry<String,Object> e:values.entrySet()) {
            Object v=e.getValue();String k=e.getKey();
            if(v instanceof String)edit.putString(k,(String)v);else if(v instanceof Boolean)edit.putBoolean(k,(Boolean)v);
            else if(v instanceof Integer)edit.putInt(k,(Integer)v);else if(v instanceof Long)edit.putLong(k,(Long)v);
            else if(v instanceof Float)edit.putFloat(k,(Float)v);else if(v instanceof Set)edit.putStringSet(k,(Set<String>)v);
        }
        if(!edit.commit())throw new IOException("Could not save restored settings");
    }
    static Entry restore(Context c,JSONObject data)throws Exception {
        validate(data);
        Map<String,Object> target=decodePreferences(data.getJSONObject("preferences"));
        JSONObject television=data.optJSONObject("connect");
        if(television!=null) {if(!hasConnect(c))throw new IOException("Install IMD TV Connect before restoring this backup");connect(c,"validate",television.toString());}
        Entry recovery=save(c,capture(c),true); // A durable recovery copy precedes either application's mutations.
        try {
        if(television!=null)connect(c,"restore",television.toString());
        if(data.has("wallpaper")) {
            File path=new File(c.getExternalFilesDir(null),"wallpaper.jpg");AtomicFile atomic=new AtomicFile(path);FileOutputStream out=null;
            try{out=atomic.startWrite();out.write(Base64.decode(data.getString("wallpaper"),Base64.DEFAULT));atomic.finishWrite(out);}catch(Exception e){if(out!=null)atomic.failWrite(out);throw e;}
        }
        applyPreferences(c,target);
        c.getSharedPreferences("maintenance",0).edit().putLong("lastRestore",System.currentTimeMillis()).apply();
        return recovery;
        } catch(Exception e) {throw new IOException("Restore interrupted. Recovery copy: "+recovery.name+". "+e.getMessage(),e);}
    }
}

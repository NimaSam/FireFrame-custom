package com.fireframe.home;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.text.DateFormat;
import java.util.*;

/** Remote-operated status, local export and confirmed restore. */
public class MaintenanceActivity extends Activity {
    private float scale;
    private Typeface medium,bold;
    private LinearLayout details,actions;
    private TextView message;
    private boolean busy,restored;
    private Runnable pendingStorage;
    private final Handler main=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);LocalPlaylists.start(this);
        scale=getResources().getDisplayMetrics().widthPixels/1920f;
        medium=Typeface.createFromAsset(getAssets(),"fonts/Inter-Medium.ttf");bold=Typeface.createFromAsset(getAssets(),"fonts/Inter-SemiBold.ttf");
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(px(140),px(55),px(140),px(45));page.setBackgroundColor(0xFF171F2A);
        page.addView(text("Maintenance",48,true),new LinearLayout.LayoutParams(-1,px(80)));
        LinearLayout columns=new LinearLayout(this);columns.setOrientation(LinearLayout.HORIZONTAL);
        details=new LinearLayout(this);details.setOrientation(LinearLayout.VERTICAL);
        actions=new LinearLayout(this);actions.setOrientation(LinearLayout.VERTICAL);actions.setPadding(px(50),0,0,0);
        columns.addView(details,new LinearLayout.LayoutParams(0,-2,1));columns.addView(actions,new LinearLayout.LayoutParams(0,-2,1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(columns);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        message=text("Checking status…",30,false);message.setTextColor(0xFFDCE4EF);message.setPadding(0,px(20),0,0);page.addView(message,new LinearLayout.LayoutParams(-1,px(110)));
        setContentView(page);
        button("Back up now",()->storage(this::backup));
        button("Restore backup",()->storage(this::chooseBackup));
        button("Back",this::leave);
        TextView scope=text("Includes FireFrame preferences, weather location, wallpaper, and IMD TV Connect playlists, favourites and settings.\n\nOriginal IMD TV and screensaver settings are separate. Playlist logins are not included.",28,false);
        scope.setTextColor(0xFFD0D6DF);scope.setPadding(px(12),px(26),px(12),0);actions.addView(scope);
        actions.getChildAt(0).requestFocus();refreshStatus();
    }
    private int px(float value){return Math.round(value*scale);}
    private TextView text(String value,int size,boolean strong){TextView t=new TextView(this);t.setText(value);t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));t.setTypeface(strong?bold:medium);t.setTextColor(0xFFF0F5FF);return t;}
    private void button(String label,Runnable click) {
        TextView view=text(label,36,true);view.setGravity(Gravity.CENTER_VERTICAL);view.setPadding(px(26),0,px(26),0);view.setFocusable(true);view.setFocusableInTouchMode(true);view.setClickable(true);
        view.setBackground(surface(false));view.setOnFocusChangeListener((v,focus)->v.setBackground(surface(focus)));
        view.setOnClickListener(v->{if(!busy)click.run();});LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,px(100));p.bottomMargin=px(16);actions.addView(view,p);
    }
    private GradientDrawable surface(boolean focused){GradientDrawable d=new GradientDrawable();d.setColor(focused?0xFF41556A:0xFF293747);d.setCornerRadius(px(18));if(focused)d.setStroke(px(4),0xFFF0F5FF);return d;}
    private void line(String label,String value){TextView t=text(label+"\n"+value,30,false);t.setPadding(0,0,px(18),px(26));details.addView(t);}
    private String date(long time){return time<=0?"Not yet":DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(time));}
    private void refreshStatus(){
        details.removeAllViews();line("FireFrame",MaintenanceBackup.version(this,getPackageName()));line("IMD TV Connect",MaintenanceBackup.version(this,ImdConnect.PACKAGE));
        JSONObject guide=IranGuide.snapshot(this);long fetched=guide.optLong("fetchedAt"),age=System.currentTimeMillis()-fetched;
        line("Sports guide",date(fetched)+(fetched>0?(age>=IranGuide.MAX_AGE?" · Expired":age>=IranGuide.DAY?" · Refresh overdue":" · Daily refresh"):""));
        line("Latest backup",date(getSharedPreferences("maintenance",0).getLong("lastBackup",0)));
        line("Update source","Not configured · no update downloads enabled");
        final TextView connection=text("Checking Connect…",28,false);details.addView(connection);
        if(message.getText().toString().equals("Checking status…"))message.setText("Ready · backups stay on this Fire TV");
        new Thread(()->{
            String result;
            try{Bundle s=MaintenanceBackup.connect(this,"status",null);result=s.getInt("playlists")+" playlists · "+s.getInt("channels")+" channels";}
            catch(Exception e){result=MaintenanceBackup.hasConnect(this)?"Connect maintenance unavailable":"FireFrame-only backups available";}
            final String value=result;main.post(()->{if(!isFinishing())connection.setText(value);});
        },"Maintenance status").start();
    }
    private void storage(Runnable action){
        if(Build.VERSION.SDK_INT>=23&&Build.VERSION.SDK_INT<29&&(checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)){pendingStorage=action;requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE,Manifest.permission.READ_EXTERNAL_STORAGE},51);}else action.run();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code==51){Runnable next=pendingStorage;pendingStorage=null;if(results.length==2&&results[0]==PackageManager.PERMISSION_GRANTED&&results[1]==PackageManager.PERMISSION_GRANTED){if(next!=null)next.run();}else message.setText("Storage access is needed to save and read backups in Downloads.");}}
    private interface Work {String run()throws Exception;}
    private void work(String progress,Work action,Runnable done){
        if(busy)return;busy=true;message.setText(progress);
        new Thread(()->{String result;boolean ok;try{result=action.run();ok=true;}catch(Exception e){result=e.getMessage()==null?"Maintenance failed":e.getMessage();ok=false;}
            final String output=result;final boolean success=ok;main.post(()->{busy=false;if(isFinishing())return;if(success&&done!=null)done.run();message.setText(output);});
        },"Local maintenance").start();
    }
    private void backup(){work("Saving backup…",()->{MaintenanceBackup.Entry e=MaintenanceBackup.save(this,MaintenanceBackup.capture(this),false);return "Saved to Downloads / FireFrame\n"+e.name;},this::refreshStatus);}
    private void chooseBackup(){
        work("Reading local backups…",()->{
            List<MaintenanceBackup.Entry> entries=MaintenanceBackup.list(this);
            main.post(()->showBackups(entries));return entries.isEmpty()?"No backups in Downloads / FireFrame":"Choose a backup to preview";
        },null);
    }
    private void showBackups(List<MaintenanceBackup.Entry> entries){
        if(isFinishing()||entries.isEmpty())return;
        int count=Math.min(entries.size(),30);String[] labels=new String[count];
        for(int i=0;i<count;i++)labels[i]=entries.get(i).name.replace(MaintenanceBackup.PREFIX,"").replace(".json","");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Restore backup · newest first").setItems(labels,(d,which)->preview(entries.get(which))).setNegativeButton("Cancel",null).create();dialog.show();dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF171F2A));enlarge(dialog.getWindow().getDecorView());
    }
    private void preview(MaintenanceBackup.Entry entry){work("Validating backup…",()->{
        JSONObject data=MaintenanceBackup.read(this,entry);
        JSONObject connect=data.optJSONObject("connect");
        if(connect!=null)MaintenanceBackup.connect(this,"validate",connect.toString());
        main.post(()->confirm(data));return "Backup checked · no changes made";
    },null);}
    private void confirm(JSONObject data){
        if(isFinishing())return;
        JSONObject tv=data.optJSONObject("connect");int playlists=tv==null?0:tv.optJSONArray("playlists").length();
        String summary="Created "+date(data.optLong("createdAt"))+"\nFireFrame "+data.optString("fireframeVersion")+"\n"+playlists+" IPTV playlists\n\nHome preferences will be replaced. IPTV selections are merged with existing playlists and favourites. A recovery backup is saved first.";
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Restore this backup?").setMessage(summary).setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->work("Restoring… Keep this screen open.",()->{MaintenanceBackup.Entry recovery=MaintenanceBackup.restore(this,data);restored=true;return "Restored successfully.\nRecovery copy: "+recovery.name;},this::refreshStatus)).create();
        dialog.show();dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF171F2A));enlarge(dialog.getWindow().getDecorView());dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }
    private void enlarge(View view){if(view instanceof TextView)((TextView)view).setTextSize(TypedValue.COMPLEX_UNIT_PX,px(30));if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)enlarge(group.getChildAt(i));}}
    private void leave(){if(busy){message.setText("Please wait for the backup or restore to finish.");return;}if(restored)startActivity(new Intent(this,MainActivity.class).putExtra("maintenance_restored",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_NEW_TASK));finish();}
    @Override public void onBackPressed(){leave();}
}

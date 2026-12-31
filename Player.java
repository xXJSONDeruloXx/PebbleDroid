package io.github.jsonderulo.pebbledroid;

import android.app.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Locale;

public class Player extends Activity {
    static final String SOURCE="https://raw.githubusercontent.com/ericmigi/pebble-qemu-wasm/aefa8f180c31c63e3271fbde60ec2021a4878677/firmware/";
    static final String[][] MODELS={
        {"Pebble Time","basalt","pebble-snowy-bb","a1dbf60aa29cb4dad025f7a40f3dfb4ed1c8224e94359aaf9221e59148b9b7e7","2c713053e18358dc38b95c1f18fa905a76faeb90c30daf392ae2757f3a29b431"},
        {"Time Round","chalk","pebble-s4-bb","d31bfc41011af60756df2731484f665e41055b87f2fe028dd3fee992d30a11df","38a2cc198cd3506e5256fbf97845796b56cf246765d53e831d2b6385ed9507c1"},
        {"Time 2","full","pebble-snowy-emery-bb","b8137176d19a8bea51b815485748dcff94018159f1e350b3e3d053053a8bbb83","7184c02258f374651c721a44c8f00ad6893767751613d28b27868995b3e26f47"}
    };
    static final int LIME=0xffb7e765, INK=0xff14171b;
    Session session;
    LinearLayout root;
    ImageView screen;
    TextView status;
    int generation;
    String[] model;
    boolean busy;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        root=stack(false);
        root.setBackgroundColor(INK);
        root.setOnApplyWindowInsetsListener((v,i)->{
            int p=dp(10);
            v.setPadding(p+i.getSystemWindowInsetLeft(),p+i.getSystemWindowInsetTop(),
                    p+i.getSystemWindowInsetRight(),p+i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(root);
        watches("");
    }

    int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout stack(boolean row) {
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(row?0:1);
        v.setGravity(Gravity.CENTER);
        return v;
    }
    TextView text(String s, int size, int color) {
        TextView v=new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        return v;
    }
    TextView button(String s, boolean accent) {
        TextView b=text(s,16,accent?INK:Color.WHITE);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(accent?LIME:0xff2b3039);
        bg.setCornerRadius(dp(16));
        b.setBackground(bg);
        b.setFocusable(true);
        b.setOnFocusChangeListener((v,f)->bg.setStroke(dp(2),f?Color.WHITE:Color.TRANSPARENT));
        return b;
    }
    File folder(String[] m) {return new File(getFilesDir(),m[1]);}

    void watches(String message) {
        generation++;
        if(session!=null) session.close();
        session=null;
        screen=null;
        root.removeAllViews();
        root.setKeepScreenOn(false);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll,-1,-1);
        LinearLayout menu=stack(false);
        scroll.addView(menu);
        menu.addView(text("PebbleDroid",34,Color.WHITE),-1,dp(58));
        int width=Math.min(dp(348),getResources().getDisplayMetrics().widthPixels-dp(56));
        for(String[] m:new String[][]{MODELS[2],MODELS[0],MODELS[1]}){
            boolean ready=new File(folder(m),"ready").exists();
            String edition=m[1].equals("full")?"Full OS":"SDK";
            TextView b=button((ready?"Open  ":"Get  ")+m[0]+"    ·    "+edition,ready);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(width,dp(53));
            lp.setMargins(0,dp(8),0,0);
            menu.addView(b,lp);
            b.setOnClickListener(v->{
                if(ready) start(m);
                else new AlertDialog.Builder(this).setTitle("Get "+m[0]+"?")
                    .setMessage("Download the "+m[1]+" emulator firmware (18 MB) from ericmigi/pebble-qemu-wasm on GitHub? Only download firmware you have permission to use. After setup, this watch runs offline.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Download",(d,i)->install(m)).show();
            });
        }
        status=text(message.isEmpty()?"Try Time 2 first. The SDK watches only include the watchface menu.":message,14,0xffc7cad1);
        status.setPadding(dp(8),dp(14),dp(8),dp(8));
        menu.addView(status,width,-2);
    }

    void install(String[] m) {
        busy=true;
        root.removeAllViews();
        root.setKeepScreenOn(true);
        status=text("Connecting to GitHub…",18,LIME);
        root.addView(status,-1,-1);
        new Thread(()->{
            try {
                File dir=folder(m);
                dir.mkdirs();
                fetch(dir,m,"micro",3);
                fetch(dir,m,"spi",4);
                if(!new File(dir,"ready").createNewFile()) throw new IOException("Unable to save watch");
                runOnUiThread(()->{busy=false;if(!isDestroyed())start(m);});
            } catch(Exception e) {
                runOnUiThread(()->{busy=false;if(!isDestroyed())watches("Setup failed. "+e.getMessage());});
            }
        }).start();
    }

    void fetch(File dir,String[] m,String name,int hashIndex) throws Exception {
        URL url=new URL(SOURCE+m[1]+"/qemu_"+name+"_flash.bin");
        HttpURLConnection conn=(HttpURLConnection)url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        File part=new File(dir,"download");
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            if(conn.getResponseCode()!=200) throw new IOException("GitHub returned "+conn.getResponseCode());
            try(InputStream in=conn.getInputStream(); OutputStream out=new FileOutputStream(part)){
                byte[] buffer=new byte[65536];
                int n,total=0,shown=-1;
                while((n=in.read(buffer))!=-1) {
                    if(isDestroyed()) throw new IOException("Cancelled");
                    total+=n;
                    if(total>33554432) throw new IOException("Unexpected file size");
                    int mb=total>>20;
                    if(mb!=shown) {
                        shown=mb;
                        runOnUiThread(()->status.setText(m[0]+"\n"+name+" flash  ·  "+mb+" MiB"));
                    }
                    out.write(buffer,0,n);
                    digest.update(buffer,0,n);
                }
            }
            StringBuilder sum=new StringBuilder();
            for(byte b:digest.digest()) sum.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!m[hashIndex].contentEquals(sum)) throw new IOException("Unexpected firmware checksum");
            if(!part.renameTo(new File(dir,name))) throw new IOException("Cannot save firmware");
        } finally { conn.disconnect(); part.delete(); }
    }

    void start(String[] m) {
        int id=++generation;
        model=m;
        watch();
        try {
            session=new Session(folder(m),getApplicationInfo().nativeLibraryDir,m[2],
                bitmap->runOnUiThread(()->{
                    if(id==generation) {
                        screen.setImageBitmap(bitmap);
                        screen.getDrawable().setFilterBitmap(false);
                    }
                }),
                problem->runOnUiThread(()->{if(id==generation)watches(problem);}));
        } catch(IOException e) {watches(e.getMessage());}
    }

    void watch() {
        root.removeAllViews();
        root.setKeepScreenOn(true);
        LinearLayout body=stack(true);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout left=stack(false),right=stack(false);
        body.addView(left,dp(70),-1);
        ImageView old=screen;
        screen=new ImageView(this);
        screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        screen.setBackgroundColor(Color.BLACK);
        if(old!=null) screen.setImageDrawable(old.getDrawable());
        body.addView(screen,new LinearLayout.LayoutParams(0,-1,1));
        body.addView(right,dp(70),-1);
        control(left,"Back","q");
        control(right,"▲","w");
        control(right,"OK","s");
        control(right,"▼","x");
        TextView exit=text("‹  Watches     /     "+model[0],15,LIME);
        exit.setOnClickListener(v->watches(""));
        root.addView(exit,-1,dp(46));
    }
    void control(LinearLayout column,String name,String key) {
        TextView b=button(name,key.equals("s"));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(60),dp(55));
        lp.setMargins(0,dp(5),0,dp(5));
        column.addView(b,lp);
        b.setOnTouchListener((v,e)->{
            int a=e.getActionMasked();
            if(session!=null && (a==0||a==1||a==3)){
                v.setAlpha(a==0?.5f:1f);
                session.key(key,a==0);
            }
            return true;
        });
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if(session!=null){
            String key=null;
            switch(e.getKeyCode()){
                case KeyEvent.KEYCODE_DPAD_UP:key="w"; break;
                case KeyEvent.KEYCODE_DPAD_DOWN:key="x"; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_BUTTON_B:key="q"; break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER:key="s"; break;
            }
            if(key!=null){
                if(e.getRepeatCount()==0) session.key(key,e.getAction()==0);
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(session!=null)watch();
        else if(!busy)watches(status.getText().toString());
    }
    @Override public void onBackPressed(){
        if(session!=null)watches("");
        else if(!busy)super.onBackPressed();
    }
    @Override protected void onStop(){
        if(session!=null)session.send("stop");
        super.onStop();
    }
    @Override protected void onStart(){
        super.onStart();
        if(session!=null)session.send("cont");
    }
    @Override protected void onDestroy(){
        generation++;
        if(session!=null)session.close();
        super.onDestroy();
    }
}

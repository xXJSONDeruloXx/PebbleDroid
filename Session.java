package io.github.jsonderulo.pebbledroid;

import android.graphics.Bitmap;

import android.net.*;
import android.util.Log;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Session {
    final Process process;
    final File home;
    final ExecutorService commands = Executors.newSingleThreadExecutor();
    volatile LocalSocket control, screen;
    volatile boolean closed;
    final Consumer<Bitmap> render;
    final Consumer<String> error;

    Session(File home, String lib, String board, Consumer<Bitmap> render, Consumer<String> error) throws IOException {
        this.home = home;
        this.render = render;
        this.error = error;
        for (String s : new String[]{"vnc","qmp"}) new File(home,s).delete();
        File maps = new File(home, "keymaps");
        maps.mkdirs();
        // VNC requires a layout even though all keys arrive over QMP.
        new File(maps, "en-us").createNewFile();
        ProcessBuilder pb = new ProcessBuilder(lib + "/libplayer.so", "-L", ".",
                "-M", board, "-kernel", "micro",
                "-drive", "if=none,id=spi-flash,file=spi,format=raw",
                "-serial", "null", "-serial", "null",
                "-nic", "none", "-display", "none", "-serial", "null", "-monitor", "none",
                "-vnc","unix:vnc","-qmp","unix:qmp,server=on,wait=off");
        int offset=java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())/1000;
        pb.environment().put("TZ_OFFSET_SEC",Integer.toString(offset));
        process = pb.directory(home).redirectOutput(new File("/dev/null"))
            .redirectError(new File(home,"engine.log")).start();
        
        new Thread(() -> {
            try {
                control = connect("qmp");
                BufferedReader lines = new BufferedReader(new InputStreamReader(control.getInputStream()));
                if (lines.readLine()==null) throw new EOFException();
                send("qmp_capabilities");
                while (!closed && lines.readLine()!=null) {}
            } catch (Exception e) { fail(e); }
        }).start();
        new Thread(() -> {
            try { frames(); } catch (Exception e) { fail(e); }
        }).start();
    }

    private void fail(Exception e) {
        if (closed) return;
        Log.e("PebbleDroid","Session",e);
        String reason = e.toString();
        try (BufferedReader reader = new BufferedReader(new FileReader(new File(home,"engine.log")))) {
            String line;
            while ((line=reader.readLine())!=null) {
                Log.w("PebbleDroid",line);
                if (!line.isEmpty()) reason=line;
            }
        } catch (IOException ignored) {}
        error.accept(reason);
    }

    void close() {
        closed=true;
        commands.shutdownNow();
        process.destroy();
        new Thread(() -> {
            try {
                if (!process.waitFor(2,TimeUnit.SECONDS)) process.destroyForcibly();
                if (control!=null) control.close();
                if (screen!=null) screen.close();
            } catch (Exception e) { Log.w("PebbleDroid","Closing",e); }
        }).start();
    }

    private LocalSocket connect(String path) throws Exception {
        for (int i=0;i<300 && !closed && process.isAlive();i++) {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(new File(home,path).getPath(),LocalSocketAddress.Namespace.FILESYSTEM));
                return s;
            } catch (IOException e) { s.close(); Thread.sleep(50); }
        }
        throw new IOException("Engine stopped or timed out starting "+path);
    }

    void send(String command) {
        write("{\"execute\":\""+command+"\"}");
    }

    private void write(String json) {
        if (control==null || closed) return;
        commands.execute(() -> {
            try { control.getOutputStream().write((json+"\n").getBytes("UTF-8")); }
            catch (IOException e) { fail(e); }
        });
    }

    private void event(String data) {
        write("{\"execute\":\"input-send-event\",\"arguments\":{\"events\":[" + data + "]}}");
    }

    private long pressed;

    private void holdUntil(long start, long duration) {
        if (closed || control==null) return;
        commands.execute(()->{
            long delay=start+duration-android.os.SystemClock.uptimeMillis();
            if(delay>0) android.os.SystemClock.sleep(delay);
        });
    }

    void key(String code, boolean down) {
        if(down) pressed=android.os.SystemClock.uptimeMillis();
        else holdUntil(pressed,100);
        event("{\"type\":\"key\",\"data\":{\"down\":"+down+",\"key\":{\"type\":\"qcode\",\"data\":\""+code+"\"}}}");
    }

    private void frames() throws Exception {
        screen=connect("vnc");
        DataInputStream in=new DataInputStream(new BufferedInputStream(screen.getInputStream(),65536));
        DataOutputStream out=new DataOutputStream(screen.getOutputStream());
        in.readFully(new byte[12]);
        out.writeBytes("RFB 003.008\n");
        byte[] methods = new byte[in.readUnsignedByte()];
        in.readFully(methods);
        out.writeByte(1);
        if (in.readInt()!=0) throw new IOException("Display refused connection");
        out.writeByte(1);
        int width=in.readUnsignedShort(), height=in.readUnsignedShort();
        in.readFully(new byte[16]);
        in.readFully(new byte[in.readInt()]);
        out.write(new byte[]{0,0,0,0,32,24,0,1,0,-1,0,-1,0,-1,16,8,0,0,0,0});
        out.writeInt(0x02000002);
        out.writeInt(0);
        out.writeInt(-223);
        Bitmap bitmap=null;
        byte[] bytes=new byte[0];
        int[] pixels=new int[0];
        boolean full=true;
        while (!closed) {
            if (width<1 || height<1 || width>2048 || height>2048) throw new IOException("Invalid display size");
            if (full) bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            out.writeShort(full?0x0300:0x0301);
            out.writeInt(0);
            out.writeShort(width);
            out.writeShort(height);
            full=false;
            int type;
            while ((type=in.readUnsignedByte())!=0) {
                if (type==2) continue;
                if (type!=3) throw new IOException("Unexpected display message "+type);
                in.readFully(new byte[3]);
                in.readFully(new byte[in.readInt()]);
            }
            in.readByte();
            int rects=in.readUnsignedShort();
            for (int i=0;i<rects;i++) {
                int x=in.readUnsignedShort(),y=in.readUnsignedShort(),w=in.readUnsignedShort(),h=in.readUnsignedShort();
                int encoding=in.readInt();
                if (encoding==-223) { width=w; height=h; full=true; break; }
                if (encoding!=0 || x+w>width || y+h>height) throw new IOException("Invalid display rectangle");
                if(pixels.length<w*h) {
                    bytes=new byte[w*h*4];
                    pixels=new int[w*h];
                }
                in.readFully(bytes,0,w*h*4);
                java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels,0,w*h);
                for(int j=0;j<w*h;j++) pixels[j]|=0xff000000;
                bitmap.setPixels(pixels,0,w,x,y,w,h);
            }
            if (!full && rects>0) render.accept(bitmap.copy(Bitmap.Config.ARGB_8888,false));
        }
    }
}

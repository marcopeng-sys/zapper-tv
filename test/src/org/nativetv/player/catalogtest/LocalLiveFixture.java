package org.nativetv.player.catalogtest;
import android.content.Context;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.*;
import javax.net.ssl.*;
/** Original synthetic local HTTPS live HLS only. No external streams. */
final class LocalLiveFixture implements AutoCloseable {
    final Context context;final SSLServerSocket server;final Thread worker;final SSLSocketFactory original;
    final AtomicInteger manifests=new AtomicInteger(),segments=new AtomicInteger();
    final AtomicBoolean recover=new AtomicBoolean(),fail=new AtomicBoolean();volatile boolean closed;
    LocalLiveFixture(Context c)throws Exception{
        context=c;char[] password="fixture-only".toCharArray();KeyStore keys=KeyStore.getInstance("PKCS12");
        try(InputStream in=c.getAssets().open("hls-fixture.p12")){keys.load(in,password);}
        KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,password);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),new java.security.SecureRandom());
        original=HttpsURLConnection.getDefaultSSLSocketFactory();HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
        server=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket(0,16,InetAddress.getByName("127.0.0.1"));server.setSoTimeout(1000);
        worker=new Thread(this::serve,"synthetic-live-hls");worker.setDaemon(true);worker.start();
    }
    String url(){return "https://127.0.0.1:"+server.getLocalPort()+"/live.m3u8";}
    byte[] playlist(){
        StringBuilder s=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n");
        int count=recover.get()?12:3;
        for(int i=0;i<count;i++)s.append("#EXTINF:2.000,\n").append(String.format(java.util.Locale.ROOT,"seg%02d.ts\n",i));
        if(recover.get())s.append("#EXT-X-ENDLIST\n");return s.toString().getBytes(StandardCharsets.UTF_8);
    }
    byte[] asset(String path)throws IOException{try(InputStream in=context.getAssets().open("live/"+path);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
    void serve(){
        while(!closed)try(SSLSocket socket=(SSLSocket)server.accept()){
            socket.setSoTimeout(3000);BufferedReader in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
            String first=in.readLine();if(first==null)continue;String path=first.split(" ")[1];String range=null,line;
            for(int i=0;i<80&&(line=in.readLine())!=null&&!line.isEmpty();i++)if(line.toLowerCase(java.util.Locale.ROOT).startsWith("range:"))range=line.substring(6).trim();
            byte[] data;String content;
            if(fail.get()){data=new byte[0];content="text/plain";respond(socket,data,content,503,null);continue;}
            if(path.equals("/live.m3u8")){manifests.incrementAndGet();data=playlist();content="application/vnd.apple.mpegurl";}
            else if(path.matches("/seg[0-9]{2}\\.ts")){segments.incrementAndGet();data=asset(path.substring(1));content="video/mp2t";}
            else{respond(socket,new byte[0],"text/plain",404,null);continue;}
            respond(socket,data,content,200,range);
        }catch(SocketTimeoutException ignored){}catch(Exception e){if(!closed)android.util.Log.w("LocalLiveFixture","synthetic fixture request failed",e);}
    }
    void respond(SSLSocket socket,byte[] data,String type,int status,String range)throws IOException{
        int from=0,to=data.length-1;
        if(status==200&&range!=null&&range.startsWith("bytes=")&&data.length>0)try{
            String[] parts=range.substring(6).split("-",-1);from=Integer.parseInt(parts[0]);if(parts.length>1&&!parts[1].isEmpty())to=Math.min(to,Integer.parseInt(parts[1]));if(from>=0&&from<=to){status=206;}else{from=0;to=data.length-1;}
        }catch(Exception ignored){}
        int len=Math.max(0,to-from+1);String h="HTTP/1.1 "+status+(status==206?" Partial Content":status==200?" OK":" Error")+"\r\nContent-Type: "+type+"\r\nContent-Length: "+len+"\r\nConnection: close\r\nCache-Control: no-store\r\n";
        if(status==206)h+="Content-Range: bytes "+from+"-"+to+"/"+data.length+"\r\n";
        OutputStream out=socket.getOutputStream();out.write((h+"\r\n").getBytes(StandardCharsets.US_ASCII));if(len>0)out.write(data,from,len);out.flush();
    }
    @Override public void close(){closed=true;try{server.close();}catch(IOException ignored){}HttpsURLConnection.setDefaultSSLSocketFactory(original);}
}

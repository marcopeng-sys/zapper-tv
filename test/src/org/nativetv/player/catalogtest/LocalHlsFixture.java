package org.nativetv.player.catalogtest;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;

/** Local, test-only TLS server with synthetic manifest text; no media segments. */
final class LocalHlsFixture implements AutoCloseable {
    final AtomicInteger requests=new AtomicInteger(),nonMaster=new AtomicInteger();
    final SSLServerSocket server;final Thread worker;final SSLSocketFactory original;volatile boolean closed;
    final String master;
    LocalHlsFixture(Context context,String manifest)throws Exception{
        master=manifest;char[] password="fixture-only".toCharArray();
        KeyStore keys=KeyStore.getInstance("PKCS12");
        try(InputStream in=context.getAssets().open("hls-fixture.p12")){keys.load(in,password);}
        KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,password);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),new java.security.SecureRandom());
        original=HttpsURLConnection.getDefaultSSLSocketFactory();HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
        server=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket(0,8,InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(1000);
        worker=new Thread(this::serve,"synthetic-hls-tls");worker.setDaemon(true);worker.start();
    }
    String url(String path){return "https://127.0.0.1:"+server.getLocalPort()+path;}
    void serve(){
        while(!closed){
            try(SSLSocket socket=(SSLSocket)server.accept()){
                socket.setSoTimeout(3000);
                BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
                String line=reader.readLine();if(line==null)continue;
                requests.incrementAndGet();String[] request=line.split(" ");String path=request.length>1?request[1]:"";
                for(int i=0;i<80;i++){line=reader.readLine();if(line==null||line.isEmpty())break;}
                OutputStream out=socket.getOutputStream();
                if("/redirect.m3u8".equals(path)){
                    out.write("HTTP/1.1 302 Found\r\nLocation: /master.m3u8\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                }else if("/master.m3u8".equals(path)){
                    byte[] body=master.getBytes(StandardCharsets.UTF_8);
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(body);
                }else{nonMaster.incrementAndGet();out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));}
                out.flush();
            }catch(SocketTimeoutException ignored){}catch(Exception e){if(!closed)android.util.Log.w("LocalHlsFixture","synthetic TLS fixture exception",e);}
        }
    }
    @Override public void close(){closed=true;try{server.close();}catch(IOException ignored){}HttpsURLConnection.setDefaultSSLSocketFactory(original);}
}

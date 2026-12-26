package org.nativetv.player;
import android.os.*;
/** Internal same-UID Messenger messages. All media operations are session and connection tagged. */
final class PlaybackProtocol {
 static final int HELLO=1,OPEN=2,CLOSE=3,TERMINATE=4,VOLUME=5,PAUSE=6,POSITION=7,TRACKS=8,SELECT_CAPTION=9;
 static final int READY=101,PREPARED=102,INFO=103,SIZE=104,ERROR=105,COMPLETE=106,CLOSED=107,VOLUME_RESULT=108,POSITION_RESULT=109,TRACKS_RESULT=110,CAPTION_SELECTED=111,CAPTION=112,CLOSE_FAILED=113;
 static final String NONCE="nonce",SESSION="session";
 static Message message(int what,long nonce,long session,Bundle data){Message m=Message.obtain(null,what);Bundle b=data==null?new Bundle():data;b.putLong(NONCE,nonce);b.putLong(SESSION,session);m.setData(b);return m;}
}

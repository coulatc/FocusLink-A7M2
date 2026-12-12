package cn.focuslink.camera;

import android.app.Activity;
import android.content.Intent;
import android.nfc.*;
import android.os.*;

public final class NfcEntry extends Activity {
    static final String TYPE="application/x-sony-pmm";
    private static SonyTag pending;
    private static boolean tapped;
    static boolean tapped(){return tapped;}
    static SonyTag consume(){SonyTag result=pending;pending=null;tapped=false;return result;}
    static SonyTag read(Intent i){
        try{
            Parcelable[] messages=i.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES);
            if(messages!=null)for(Parcelable msg:messages){
                if(!(msg instanceof NdefMessage))continue;
                for(NdefRecord record:((NdefMessage)msg).getRecords()){
                    if(TYPE.equals(record.toMimeType()))return SonyTag.parse(record.getPayload());
                }
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Intent i=getIntent();
        if(NfcAdapter.ACTION_NDEF_DISCOVERED.equals(i.getAction())&&TYPE.equals(i.getType())){
            pending=read(i);tapped=true;
            startActivity(new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }
}

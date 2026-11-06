package at.koan.metronom;
import android.app.*;
import android.os.*;
import android.media.*;
import android.view.*;
import android.widget.*;
public class MainActivity extends Activity {
 final Handler handler=new Handler(); int bpm=120,beats=4,position; long next,tap; boolean running;
 final boolean[][] pattern=new boolean[2][16]; 
 BeatAudio audio; TextView display,tempo; Button start;
 final Runnable pulse=new Runnable(){public void run(){
  if(!running)return;
  display.setText(Integer.toString(position+1));
  audio.beat(position,pattern[0][position],pattern[1][position]);
  
  position=(position+1)%beats; next+=60000L/bpm;
  handler.postAtTime(this,Math.max(next,SystemClock.uptimeMillis()+1));
 }};
 public void onCreate(Bundle state){super.onCreate(state);
  var prefs=getPreferences(0); bpm=prefs.getInt("bpm",120); beats=prefs.getInt("beats",4);
  
  setVolumeControlStream(AudioManager.STREAM_MUSIC);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(24,48,24,24);
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(24,i.getSystemWindowInsetTop()+24,24,i.getSystemWindowInsetBottom()+24);return i;});
  ScrollView scroll=new ScrollView(this);scroll.addView(root);setContentView(scroll);
  TextView title=new TextView(this);title.setText("Metronom");title.setTextSize(32);root.addView(title);
  tempo=new TextView(this);tempo.setTextSize(24);root.addView(tempo);
  SeekBar slider=new SeekBar(this);slider.setMax(280);slider.setProgress(bpm-20);root.addView(slider);
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){bpm=p+20;refresh();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
  Button tapButton=new Button(this);tapButton.setText("Tap tempo");root.addView(tapButton);tapButton.setOnClickListener(v->{long now=SystemClock.elapsedRealtime();long delta=now-tap;if(delta>=200&&delta<=3000)slider.setProgress((int)(60000/delta)-20);tap=now;});
  TextView meter=new TextView(this);meter.setText("Beats per bar");root.addView(meter);
  NumberPicker count=new NumberPicker(this);count.setMinValue(1);count.setMaxValue(16);count.setValue(beats);root.addView(count);count.setOnValueChangedListener((p,o,n)->{beats=n;position=0;});
  for(int track=0;track<2;track++){final int t=track;
   TextView label=new TextView(this);label.setText((track==0?"Click WAV":"English counting")+" — enabled beats");root.addView(label);
   for(int row=0;row<2;row++){LinearLayout line=new LinearLayout(this);root.addView(line);
    for(int col=0;col<8;col++){int index=row*8+col;CheckBox box=new CheckBox(this);box.setText(""+(index+1));pattern[t][index]=prefs.getBoolean("audio_v2:"+t+":"+index,true);box.setChecked(pattern[t][index]);line.addView(box,new LinearLayout.LayoutParams(0,64,1));box.setOnCheckedChangeListener((v,c)->pattern[t][index]=c);}
   }
  }
  display=new TextView(this);display.setTextSize(64);display.setGravity(Gravity.CENTER);root.addView(display);
  start=new Button(this);start.setText("Start");root.addView(start);start.setOnClickListener(v->{if(running)stop();else{running=true;position=0;next=SystemClock.uptimeMillis();getWindow().addFlags(128);start.setText("Stop");pulse.run();}});
  start.setEnabled(false); start.setText("Loading audio…"); audio=new BeatAudio(this,()->{start.setEnabled(true);start.setText("Start");});
  refresh();
 }
 void refresh(){tempo.setText(bpm+" BPM");}
 void stop(){running=false;handler.removeCallbacks(pulse);if(audio!=null)audio.stop();getWindow().clearFlags(128);if(start!=null)start.setText("Start");}
 protected void onPause(){super.onPause();stop();var edit=getPreferences(0).edit().putInt("bpm",bpm).putInt("beats",beats);for(int t=0;t<2;t++)for(int i=0;i<16;i++)edit.putBoolean("audio_v2:"+t+":"+i,pattern[t][i]);edit.apply();}
 protected void onDestroy(){stop();if(audio!=null)audio.release();super.onDestroy();}
}


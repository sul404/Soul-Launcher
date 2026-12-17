package soul.home;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static soul.home.Layout.*;

/** Runs in an isolated emulator. Does not change the device's default home or permissions. */
public final class HomeSmoke extends Instrumentation {
    private Home home;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private void ui(Runnable task){
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{
            try{task.run();}catch(Throwable failure){error.set(failure);}
        });
        if(error.get()!=null)throw new AssertionError(error.get());
        waitForIdleSync();
    }
    private void touch(int action,float x,float y){
        long now=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(now,now,action,x,y,0);
        home.board.dispatchTouchEvent(event);event.recycle();
    }
    private void swipeLeft(){
        float w=home.board.getWidth(),y=home.board.getHeight()*.5f;
        touch(MotionEvent.ACTION_DOWN,w*.76f,y);
        touch(MotionEvent.ACTION_MOVE,w*.45f,y);
        check(home.board.offset<0,"No direct swipe tracking");
        touch(MotionEvent.ACTION_UP,w*.18f,y);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context ctx=getTargetContext();
            SharedPreferences prefs=ctx.getSharedPreferences("soul.home.v2",Context.MODE_PRIVATE);
            prefs.edit().putBoolean("homePrompt",true).putInt("cols",6).putInt("rows",10).commit();
            Intent open=new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home=(Home)startActivitySync(open);
            for(int n=0;n<60;n++){
                waitForIdleSync();
                if(home.loaded&&home.board.getWidth()>0)break;
                SystemClock.sleep(150);
            }
            ui(()->{
                check(home.loaded&&!home.apps.isEmpty(),"Launchable apps missing");
                check(home.cols==6&&home.rows==10&&!home.labels,"Grid / labels");
                Set<String> present=new HashSet<>();
                for(Tile t:home.items)present.addAll(t.apps);
                check(present.containsAll(home.apps.keySet()),"Installed apps omitted");
                check(home.getPackageManager().checkPermission("android.permission.INTERNET",home.getPackageName())
                        ==android.content.pm.PackageManager.PERMISSION_DENIED,"Internet permission present");
                // Keep distinct, inactive-profile tiles across real package-change callbacks.
                // Duplicating a live activity is invalid and reconcile removes it on reload.
                while(home.items.size()<68){
                    home.items.add(new Tile("-9|sample.test/.App"+home.items.size()));
                }
                home.render(false);
            });
            ui(()->{
                check(home.pages>=2,"Overflow pages");
                swipeLeft();
                check(home.page==1,"Release failed: "+home.page+"/"+home.pages+" sheet="+(home.sheet!=null));
            });
            SystemClock.sleep(320);
            ui(()->{
                check(home.page==1,"After settle: "+home.page+"/"+home.pages+" items="+home.items.size());
                home.page=home.pages-1;home.render(false);
                swipeLeft();
                check(home.sheet!=null&&home.sheet.isShowing(),"No shortcut picker after final page");
                home.close();
                home.page=0;home.render(false);
            });
            ui(()->{
                home.settings();
            });
            SystemClock.sleep(300);
            ui(()->{
                check(home.sheet.isShowing(),"Settings did not open");
                check(home.desk.getScaleX()<1f&&Math.abs(home.desk.getScaleX()-home.desk.getScaleY())<.001f,"Preview distorted");
                home.gridMenu();
            });
            ui(()->home.appearance());
            ui(()->home.gestures());
            ui(()->home.search());
            ui(()->{check(home.sheet.isShowing(),"Search missing");home.close();});
            ui(()->{
                Tile t=home.items.get(0);
                home.resize(t,2,1);check(home.width(t)==2*home.cw,"Wide tile");
                home.resize(t,1,1);
                home.startSelection(t);home.select(home.items.get(1));
                check(home.chosen.size()==2,"Multi-select");
                Tile group=combine(home.items,home.chosen);
                home.completeAction(group);
                check(group.group(),"Group creation");home.folder(group);
            });
            ui(()->{
                home.close();split(home.items,home.items.get(0));
                prefs.edit().putBoolean("dock",true).apply();seedDock(home.items);home.refreshGrid();
                check(home.dockItems.size()==4,"Pin favorites");
                for(Tile pin:home.dockItems)check(pin.page==DOCK,"Dock duplicates");
                home.widgets();
            });
            ui(()->{
                home.close();
                WidgetHost.FullView widget=new WidgetHost.FullView(home);
                View child=new View(home);
                widget.addView(child,40,40);
                widget.measure(View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY),
                               View.MeasureSpec.makeMeasureSpec(270,View.MeasureSpec.EXACTLY));
                widget.layout(0,0,560,270);
                check(child.getWidth()==560&&child.getHeight()==270&&widget.getClipToOutline(),"Widget bounds");
                home.finish();
            });
            result.putString("stream","SOUL_SMOKE_OK  Launch, app discovery, offline, 6x10, swipe, sheets, search, resize, grouping, dock and widget bounds\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable ex){
            result.putString("stream","SOUL_SMOKE_FAILED  "+android.util.Log.getStackTraceString(ex));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}

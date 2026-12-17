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
    private boolean hasIcon(View view){
        if(view instanceof ImageView)return ((ImageView)view).getDrawable()!=null;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)if(hasIcon(group.getChildAt(i)))return true;
        }
        return false;
    }
    private void checkHome(){
        FrameLayout current=home.board.layers.get(0);
        check(home.page==0&&current!=null&&current.isShown()&&current.getChildCount()>0,"No current home");
        check(current.getTranslationX()==0f&&!home.board.busy(),"Home stuck off-screen");
        check(home.desk.getScaleX()==1f&&home.desk.getScaleY()==1f,"Home still scaled");
        int count=0;
        for(Tile t:home.items)if(home.here(t)&&!t.widget()){
            View v=home.views.get(t);
            check(v!=null&&v.isShown()&&hasIcon(v),"Empty app view on HOME");
            count++;
        }
        check(count>0,"Home without icons");
    }
    private void homeKey(){
        home.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        checkHome();
    }
    private void checkTile(ViewGroup tile){
        View strip=tile.getChildAt(0);
        TextView label=(TextView)tile.getChildAt(2);
        for(View v:new View[]{strip,label}){
            check(v.getWidth()>0&&v.getHeight()>0,"Empty theme sample");
            check(v.getLeft()>=0&&v.getRight()<=tile.getWidth()&&v.getTop()>=0&&v.getBottom()<=tile.getHeight(),"Theme overflow");
            check(Math.abs(v.getLeft()+v.getRight()-tile.getWidth())<=1,"Off-center theme");
        }
        check(Math.abs(strip.getTop()+label.getBottom()-tile.getHeight())<=1,"Vertical theme position");
        check((label.getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.CENTER_HORIZONTAL,"Theme caption gravity");
    }
    private int checkThemes(View view){
        if(view instanceof LinearLayout&&view.getContentDescription()!=null
                &&((LinearLayout)view).getChildCount()==3&&((LinearLayout)view).getChildAt(1) instanceof Space){
            checkTile((ViewGroup)view);return 1;
        }
        int n=0;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)n+=checkThemes(group.getChildAt(i));
        }
        return n;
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
                check(home.sheet==null,"Unassigned left swipe opened a picker");
                homeKey();
                home.performSwipe(home.board.getWidth()*.5f,0,0);
                check(home.sheet==null,"Unassigned right swipe opened a picker");
                for(int n=0;n<4;n++){swipeLeft();homeKey();}
                float w=home.board.getWidth(),y=home.board.getHeight()*.5f;
                touch(MotionEvent.ACTION_DOWN,w*.8f,y);touch(MotionEvent.ACTION_MOVE,w*.22f,y);
                homeKey();
            });
            SystemClock.sleep(300);
            ui(()->{
                checkHome();
                FrameLayout visible=home.board.layers.get(0);
                int n=home.items.size();
                home.loading=true;
                home.finishScan(home.epoch,new Home.Scan(),Collections.emptySet(),false);
                check(!home.loading&&home.items.size()==n&&home.board.layers.get(0)==visible,"Empty scan replaced live page");
                home.handler.removeCallbacks(home.refresh);
                Home.Scan same=new Home.Scan();same.found.putAll(home.apps);
                home.dirty=false;
                home.finishScan(home.epoch,same,Collections.emptySet(),false);
                check(home.board.layers.get(0)==visible,"Unchanged scan tore down icons");
                home.finishScan(home.epoch,same,Collections.singleton(home.apps.values().iterator().next().pkg),false);
                checkHome();
                home.settings();
            });
            SystemClock.sleep(300);
            ui(()->{
                check(home.sheet.isShowing(),"Settings did not open");
                check(home.desk.getScaleX()<1f&&Math.abs(home.desk.getScaleX()-home.desk.getScaleY())<.001f,"Preview distorted");
                home.gridMenu();
            });
            ui(()->home.appearance());
            SystemClock.sleep(300);
            ui(()->{
                check(checkThemes(home.sheet.getWindow().getDecorView())==6,"Expected six theme cards");
                for(int dir:new int[]{View.LAYOUT_DIRECTION_LTR,View.LAYOUT_DIRECTION_RTL}){
                    LinearLayout tile=home.themeTile(4,"أسود وذهبي");
                    tile.setLayoutDirection(dir);
                    tile.measure(View.MeasureSpec.makeMeasureSpec(home.d(90),View.MeasureSpec.EXACTLY),
                                 View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    tile.layout(0,0,tile.getMeasuredWidth(),tile.getMeasuredHeight());
                    checkTile(tile);
                }
                homeKey();
            });
            ui(()->{checkHome();home.gestures();});
            ui(()->home.downMenu());
            ui(()->{
                check(home.sheet.isShowing(),"Down options missing");
                home.close();home.performSwipe(0,home.d(150),0);
            });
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
                // Reconstruct the persisted personal layout before a package result is available.
                home.items.removeIf(t->!t.widget()&&t.apps.get(0).startsWith("-9|"));
                home.save();home.apps.clear();home.items.clear();home.loaded=false;
                home.restore();home.restoreLocalApps();home.render(false);
                check(!home.apps.isEmpty(),"No launchable apps before cold discovery");
                homeKey();
                home.finish();
            });
            result.putString("stream","SOUL_SMOKE_OK  Cold restore, repeated HOME, interrupted swipe, failed/unchanged/changed scans, themes RTL/LTR, gestures, offline, 6x10, search, resize, groups, dock, widgets\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable ex){
            result.putString("stream","SOUL_SMOKE_FAILED  "+android.util.Log.getStackTraceString(ex));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}

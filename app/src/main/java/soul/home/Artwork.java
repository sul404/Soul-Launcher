package soul.home;

import android.content.pm.LauncherActivityInfo;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Keep package-manager work out of touch handling, including during a fling. */
final class Artwork {
    private final Handler ui;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final LruCache<String,Drawable.ConstantState> cache=new LruCache<>(96);
    private final HashMap<String,List<WeakReference<ImageView>>> waiting=new HashMap<>();
    private int generation;
    Artwork(Handler ui){this.ui=ui;}
    void clear(){
        generation++;
        cache.evictAll();
        waiting.clear();
    }
    void close(){clear();worker.shutdownNow();}
    void load(ImageView into, Home.Entry entry, boolean high){
        if(entry==null){into.setTag(null);into.setImageDrawable(into.getContext().getPackageManager().getDefaultActivityIcon());return;}
        String key=entry.id+(high?"#large":"#normal");
        into.setTag(key);
        Drawable.ConstantState known=cache.get(key);
        if(known!=null){into.setImageDrawable(known.newDrawable(into.getResources()));return;}
        into.setImageDrawable(null);
        List<WeakReference<ImageView>> group=waiting.get(key);
        if(group!=null){group.add(new WeakReference<>(into));return;}
        group=new ArrayList<>();group.add(new WeakReference<>(into));waiting.put(key,group);
        final int token=generation;
        final LauncherActivityInfo info=entry.info;
        worker.execute(()->{
            Drawable image=null;
            try{image=info.getBadgedIcon(high?640:0);}catch(RuntimeException ignored){}
            if(image==null)try{image=info.getBadgedIcon(0);}catch(RuntimeException ignored){}
            Drawable result=image;
            ui.post(()->{
                if(token!=generation)return;
                List<WeakReference<ImageView>> targets=waiting.remove(key);
                if(targets==null)return;
                Drawable.ConstantState state=result==null?null:result.getConstantState();
                if(state!=null)cache.put(key,state);
                for(WeakReference<ImageView> ref:targets){
                    ImageView view=ref.get();
                    if(view==null||!key.equals(view.getTag()))continue;
                    Drawable icon=state==null?result:state.newDrawable(view.getResources());
                    view.setImageDrawable(icon!=null?icon:view.getContext().getPackageManager().getDefaultActivityIcon());
                }
            });
        });
    }
}

package soul.home;

import android.appwidget.*;
import android.content.Context;
import android.graphics.Outline;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.*;
import java.util.ArrayList;

/** Give providers the actual allocated area, with no additional launcher inset. */
final class WidgetHost extends AppWidgetHost {
    WidgetHost(Context context){super(context,1510);}
    @Override protected AppWidgetHostView onCreateView(Context context,int id,AppWidgetProviderInfo info){
        return new FullView(context);
    }
    static final class FullView extends AppWidgetHostView {
        int sentWidth=-1,sentHeight=-1;
        FullView(Context context){
            super(context);
            setOutlineProvider(new ViewOutlineProvider(){
                @Override public void getOutline(View view, Outline outline) {
                    float r=Math.min(23*getResources().getDisplayMetrics().density,
                                      Math.min(view.getWidth(),view.getHeight())*.25f);
                    outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),r);
                    outline.setAlpha(1);
                }
            });
            setClipToOutline(true);
        }
        @Override public void setAppWidget(int id,AppWidgetProviderInfo info){
            super.setAppWidget(id,info);
            setPadding(0,0,0,0);
        }
        @Override protected void onMeasure(int w,int h){
            // Only expand the provider root. Never alter controls or text inside it.
            if(getChildCount()==1){
                ViewGroup.LayoutParams p=getChildAt(0).getLayoutParams();
                if(p!=null){p.width=LayoutParams.MATCH_PARENT;p.height=LayoutParams.MATCH_PARENT;}
            }
            super.onMeasure(w,h);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);invalidateOutline();
        }
        void sendSize(int w,int h){
            if(w==sentWidth&&h==sentHeight)return;
            float scale=getResources().getDisplayMetrics().density;
            int x=Math.max(1,Math.round(w/scale)),y=Math.max(1,Math.round(h/scale));
            Bundle b=new Bundle();
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,x);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,x);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,y);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,y);
            b.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
            if(Build.VERSION.SDK_INT>=31){
                ArrayList<SizeF> sizes=new ArrayList<>();
                sizes.add(new SizeF(x,y));
                b.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,sizes);
            }
            updateAppWidgetOptions(b);
            sentWidth=w;sentHeight=h;
        }
    }
}

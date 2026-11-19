package edu.hitsz.aircraftwar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

public final class BaseGame extends SurfaceView implements SurfaceHolder.Callback,Runnable {
    private final SurfaceHolder holder;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final GameWorld world=new GameWorld();
    private final Bitmap bg,hero,enemy,bullet;
    private volatile boolean surfaceReady=false, activityReady=true, running=false;
    private Thread thread;
    public BaseGame(Context context){super(context);holder=getHolder();holder.addCallback(this);
        bg=BitmapFactory.decodeResource(getResources(),R.drawable.bg);
        hero=BitmapFactory.decodeResource(getResources(),R.drawable.hero);
        enemy=BitmapFactory.decodeResource(getResources(),R.drawable.mob);
        bullet=BitmapFactory.decodeResource(getResources(),R.drawable.bullet_hero);
        setFocusable(true);
    }
    @Override public void surfaceCreated(SurfaceHolder h){surfaceReady=true;start();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int ht){}
    @Override public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;stop();}
    public void pause(){activityReady=false;stop();}
    public void resume(){activityReady=true;start();}
    private synchronized void start(){if(!surfaceReady||!activityReady||running)return;running=true;thread=new Thread(this,"GameLoop");thread.start();}
    private void stop(){Thread old; synchronized(this){running=false;old=thread;thread=null;}if(old!=null&&old!=Thread.currentThread()){old.interrupt();try{old.join(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}}
    @Override public void run(){long previous=System.nanoTime();while(running){long now=System.nanoTime();float dt=(now-previous)/1_000_000_000f;previous=now;world.update(dt);Canvas c=null;try{c=holder.lockCanvas();if(c!=null)drawWorld(c);}catch(Exception ignored){}finally{if(c!=null)holder.unlockCanvasAndPost(c);}long elapsed=System.nanoTime()-now;long sleep=(16_666_667-elapsed)/1_000_000;if(sleep>0)try{Thread.sleep(sleep);}catch(InterruptedException e){break;}}}
    private void drawWorld(Canvas c){float scale=Math.min(c.getWidth()/480f,c.getHeight()/800f);float left=(c.getWidth()-480*scale)/2f,top=(c.getHeight()-800*scale)/2f;c.drawColor(Color.BLACK);c.save();c.translate(left,top);c.scale(scale,scale);
        float shift=world.background;paint.setColor(Color.WHITE);c.drawBitmap(bg,null,new RectF(0,shift-800,480,shift),paint);c.drawBitmap(bg,null,new RectF(0,shift,480,shift+800),paint);
        for(GameWorld.Object e:world.enemies)drawBitmap(c,enemy,e);
        for(GameWorld.Object b:world.bullets)drawBitmap(c,bullet,b);
        drawBitmap(c,hero,world.hero);
        paint.setColor(Color.WHITE);paint.setTextSize(28);c.drawText("SCORE " + world.score,16,40,paint);c.drawText("HP " + world.hero.hp,350,40,paint);
        if(world.over){paint.setTextSize(48);c.drawText("GAME OVER",85,380,paint);paint.setTextSize(22);c.drawText("Restart the app",165,425,paint);}c.restore();}
    private void drawBitmap(Canvas c,Bitmap image,GameWorld.Object o){paint.setColor(Color.WHITE);c.drawBitmap(image,null,new RectF(o.x-o.w/2,o.y-o.h/2,o.x+o.w/2,o.y+o.h/2),paint);}
    @Override public boolean onTouchEvent(MotionEvent event){int a=event.getActionMasked();if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE){float scale=Math.min(getWidth()/480f,getHeight()/800f);float x=(event.getX()-(getWidth()-480*scale)/2f)/scale;float y=(event.getY()-(getHeight()-800*scale)/2f)/scale;if(!world.over)world.moveHero(x,y);return true;}return a==MotionEvent.ACTION_UP||super.onTouchEvent(event);}
}

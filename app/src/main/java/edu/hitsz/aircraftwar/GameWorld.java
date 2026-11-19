package edu.hitsz.aircraftwar;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Platform-independent game state. Coordinates are in a fixed 480 x 800 world. */
public final class GameWorld {
    public static final int WIDTH = 480, HEIGHT = 800;
    public static final class Object {
        public float x, y, vx, vy;
        public final float w, h;
        public int hp;
        Object(float x,float y,float vx,float vy,float w,float h,int hp) { this.x=x; this.y=y; this.vx=vx; this.vy=vy; this.w=w; this.h=h; this.hp=hp; }
        void move(float dt) { x+=vx*dt; y+=vy*dt; if (x<w/2 || x>WIDTH-w/2) { vx=-vx; x=Math.max(w/2,Math.min(WIDTH-w/2,x)); } }
        /** Original game narrows aircraft hitboxes vertically. */
        boolean hits(Object other,boolean aircraft,boolean otherAircraft) {
            return Math.abs(x-other.x)<(w+other.w)/2f && Math.abs(y-other.y)<(h/(aircraft?2f:1f)+other.h/(otherAircraft?2f:1f))/2f;
        }
    }
    public final Object hero=new Object(WIDTH/2f,HEIGHT-90,0,0,70,70,3);
    public final List<Object> enemies=new ArrayList<>(), bullets=new ArrayList<>();
    public int score=0;
    public boolean over=false;
    public float background=0;
    private float spawnClock=0, shotClock=0;
    private final Random random=new Random();
    public void moveHero(float x,float y) { hero.x=Math.max(hero.w/2,Math.min(WIDTH-hero.w/2,x)); hero.y=Math.max(hero.h/2,Math.min(HEIGHT-hero.h/2,y)); }
    public void update(float dt) {
        if(over)return;
        dt=Math.min(dt,0.05f); background=(background+80*dt)%HEIGHT;
        spawnClock+=dt; shotClock+=dt;
        if(spawnClock>=0.7f){spawnClock-=0.7f; enemies.add(new Object(30+random.nextInt(WIDTH-60),-40,0,145,58,55,1));}
        if(shotClock>=0.22f){shotClock-=0.22f; bullets.add(new Object(hero.x,hero.y-35,0,-550,12,27,1));}
        for(Object e:enemies)e.move(dt);
        for(Object b:bullets)b.move(dt);
        Iterator<Object> bs=bullets.iterator();
        while(bs.hasNext()) { Object b=bs.next(); if(b.y<-b.h){bs.remove();continue;} for(Object e:enemies){if(e.hp>0&&b.hits(e,false,true)){e.hp--;bs.remove();if(e.hp==0)score+=10;break;}} }
        Iterator<Object> es=enemies.iterator();
        while(es.hasNext()){Object e=es.next();if(e.hp<=0||e.y>HEIGHT+e.h){es.remove();continue;}if(e.hits(hero,true,true)){es.remove();hero.hp--;if(hero.hp<=0)over=true;}}
    }
}

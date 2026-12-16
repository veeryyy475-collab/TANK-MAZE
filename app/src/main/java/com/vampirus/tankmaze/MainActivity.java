package com.vampirus.tankmaze;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.MotionEvent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.Random;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(new GameView());
    }

    static class GameView extends View {
        final int W=960, H=540;
        final Paint p=new Paint(3);
        final Random rng=new Random();
        final ArrayList<RectF> walls=new ArrayList<>();
        final ArrayList<Tank> tanks=new ArrayList<>();
        final ArrayList<Shot> shots=new ArrayList<>();
        long last=System.currentTimeMillis();
        boolean manual=false, fireHeld=false, gameOver=false;
        float joyX=0, joyY=0, joyBaseX=100, joyBaseY=445;
        int selected=0;
        String status="LAST TANK STANDING";

        class Tank {
            float x,y,a,speed=72, cooldown=0, reload=0;
            int color, ammo=10;
            boolean alive=true;
            Tank(float x,float y,int c,float angle){this.x=x;this.y=y;color=c;a=angle;}
        }
        class Shot {
            float x,y,vx,vy; int bounces=0, owner;
            Shot(float x,float y,float vx,float vy,int owner){this.x=x;this.y=y;this.vx=vx;this.vy=vy;this.owner=owner;}
        }

        GameView() {
            super(MainActivity.this);
            setLayerType(View.LAYER_TYPE_SOFTWARE,null);
            buildMap();
            resetTanks();
        }
        void buildMap(){
            walls.clear();
            // Outer border
            walls.add(new RectF(0,0,W,18)); walls.add(new RectF(0,H-18,W,H));
            walls.add(new RectF(0,0,18,H)); walls.add(new RectF(W-18,0,W,H));
            // Maze corridors with open lanes
            float[][] a={{180,18,205,175},{180,245,205,410},{180,470,205,522},
                {365,18,390,115},{365,185,390,330},{365,400,390,522},
                {555,18,580,150},{555,220,580,365},{555,435,580,522},
                {750,18,775,115},{750,185,775,350},{750,420,775,522},
                {205,145,310,170},{390,300,500,325},{580,115,690,140},
                {205,365,310,390},{580,385,690,410},{775,250,942,275}};
            for(float[] r:a) walls.add(new RectF(r[0],r[1],r[2],r[3]));
        }
        void resetTanks(){
            tanks.clear(); shots.clear(); gameOver=false;
            tanks.add(new Tank(80,80,Color.rgb(240,75,70),0));
            tanks.add(new Tank(875,80,Color.rgb(70,150,255),(float)Math.PI));
            tanks.add(new Tank(80,455,Color.rgb(75,205,115),0));
            tanks.add(new Tank(875,455,Color.rgb(255,205,65),(float)Math.PI));
        }
        float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
        boolean hitWall(float x,float y,float radius){
            for(RectF r:walls){RectF q=new RectF(r);q.inset(-radius,-radius);if(q.contains(x,y))return true;}
            return false;
        }
        Tank nearest(Tank t){
            Tank best=null; float d=Float.MAX_VALUE;
            for(Tank o:tanks) if(o!=t && o.alive){
                float z=(o.x-t.x)*(o.x-t.x)+(o.y-t.y)*(o.y-t.y);
                if(z<d){d=z;best=o;}
            } return best;
        }
        void shoot(Tank t,int index,float angle){
            if(!t.alive || t.cooldown>0)return;
            if(t.ammo<=0){ if(t.reload<=0)t.reload=1.8f; return; }
            float ux=(float)Math.cos(angle), uy=(float)Math.sin(angle);
            shots.add(new Shot(t.x+ux*22,t.y+uy*22,ux*250,uy*250,index));
            t.ammo--; t.cooldown=.48f;
            if(t.ammo==0)t.reload=1.8f;
        }
        void update(float dt){
            if(gameOver)return;
            for(int i=0;i<tanks.size();i++){
                Tank t=tanks.get(i); if(!t.alive)continue;
                t.cooldown=Math.max(0,t.cooldown-dt);
                if(t.reload>0){t.reload-=dt;if(t.reload<=0){t.ammo=10;t.reload=0;}}
                if(manual && i==selected){
                    float dx=joyX,dy=joyY;
                    if(Math.abs(dx)+Math.abs(dy)>.12f){
                        t.a=(float)Math.atan2(dy,dx);
                        moveTank(t,(float)Math.cos(t.a)*t.speed*dt,(float)Math.sin(t.a)*t.speed*dt);
                    }
                    if(fireHeld){Tank target=nearest(t);if(target!=null)shoot(t,i,(float)Math.atan2(target.y-t.y,target.x-t.x));}
                    continue;
                }
                Tank target=nearest(t); if(target==null)continue;
                float dx=target.x-t.x,dy=target.y-t.y,dist=(float)Math.hypot(dx,dy);
                float desired=(float)Math.atan2(dy,dx);
                // Dodge incoming projectiles by steering away from the closest threat.
                for(Shot b:shots) if(b.owner!=i){
                    float bd=(float)Math.hypot(b.x-t.x,b.y-t.y);
                    if(bd<95){desired+=(b.vx*(t.y-b.y)-b.vy*(t.x-b.x)>0?1:-1)*.9f;break;}
                }
                float diff=wrap(desired-t.a); t.a+=clamp(diff,-2.8f*dt,2.8f*dt);
                if(dist>135){
                    float mx=(float)Math.cos(t.a)*t.speed*dt,my=(float)Math.sin(t.a)*t.speed*dt;
                    if(!moveTank(t,mx,my)){t.a+=(rng.nextBoolean()?1:-1)*1.3f;}
                }
                if(Math.abs(wrap(desired-t.a))<.28f && dist<520)shoot(t,i,t.a);
            }
            for(int k=shots.size()-1;k>=0;k--){
                Shot b=shots.get(k);
                float nx=b.x+b.vx*dt,ny=b.y+b.vy*dt;
                boolean hx=hitWall(nx,b.y,4),hy=hitWall(b.x,ny,4);
                if(hx){b.vx=-b.vx;b.bounces++;} else b.x=nx;
                if(hy){b.vy=-b.vy;b.bounces++;} else b.y=ny;
                if(b.bounces>5 || b.x<0||b.x>W||b.y<0||b.y>H){shots.remove(k);continue;}
                boolean removed=false;
                for(int j=0;j<tanks.size();j++){
                    Tank t=tanks.get(j);
                    if(j!=b.owner && t.alive && Math.hypot(t.x-b.x,t.y-b.y)<18){
                        t.alive=false;shots.remove(k);removed=true;break;
                    }
                }
            }
            int alive=0;for(Tank t:tanks)if(t.alive)alive++;
            if(alive<=1){gameOver=true;status=alive==1?"WINNER!":"DRAW";}
        }
        boolean moveTank(Tank t,float dx,float dy){
            boolean moved=false;
            if(!hitWall(t.x+dx,t.y,16)){t.x=clamp(t.x+dx,36,W-36);moved=true;}
            if(!hitWall(t.x,t.y+dy,16)){t.y=clamp(t.y+dy,36,H-36);moved=true;}
            return moved;
        }
        float wrap(float a){while(a>(float)Math.PI)a-=2*(float)Math.PI;while(a<-(float)Math.PI)a+=2*(float)Math.PI;return a;}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float scale=Math.min(getWidth()/(float)W,getHeight()/(float)H);
            c.save();c.translate((getWidth()-W*scale)/2,(getHeight()-H*scale)/2);c.scale(scale,scale);
            long now=System.currentTimeMillis();float dt=Math.min(.04f,(now-last)/1000f);last=now;
            update(dt);
            c.drawColor(Color.rgb(21,27,35));
            p.setColor(Color.rgb(29,38,47));for(int x=18;x<W;x+=36)for(int y=18;y<H;y+=36)c.drawCircle(x,y,1.2f,p);
            p.setColor(Color.rgb(83,96,109));for(RectF r:walls)c.drawRoundRect(r,4,4,p);
            p.setColor(Color.rgb(116,132,147));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);for(RectF r:walls)c.drawRoundRect(r,4,4,p);p.setStyle(Paint.Style.FILL);
            for(Shot b:shots){p.setColor(Color.WHITE);c.drawCircle(b.x,b.y,5,p);p.setColor(Color.argb(90,255,220,120));c.drawCircle(b.x,b.y,9,p);}
            for(int i=0;i<tanks.size();i++){
                Tank t=tanks.get(i);if(!t.alive){p.setColor(Color.DKGRAY);c.drawCircle(t.x,t.y,15,p);continue;}
                c.save();c.rotate((float)Math.toDegrees(t.a),t.x,t.y);
                p.setColor(t.color);c.drawRoundRect(t.x-17,t.y-13,t.x+17,t.y+13,5,5,p);
                p.setColor(Color.rgb(30,35,40));c.drawRect(t.x+3,t.y-4,t.x+29,t.y+4,p);
                p.setColor(Color.WHITE);c.drawCircle(t.x,t.y,6,p);c.restore();
                p.setColor(Color.WHITE);p.setTextSize(13);c.drawText(t.ammo+"/10",t.x-15,t.y+29,p);
            }
            p.setColor(Color.WHITE);p.setTextSize(20);p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("TANK MAZE",25,32,p);
            p.setTextSize(14);p.setTypeface(Typeface.DEFAULT);
            int alive=0;for(Tank t:tanks)if(t.alive)alive++;
            c.drawText("ALIVE: "+alive+"     "+(manual?"MANUAL":"AI BATTLE"),25,54,p);
            p.setColor(Color.rgb(45,55,68));c.drawRoundRect(790,16,940,54,10,10,p);
            p.setColor(Color.WHITE);c.drawText(manual?"MANUAL":"AI MODE",815,41,p);
            if(manual){
                p.setColor(Color.argb(100,220,230,240));c.drawCircle(joyBaseX,joyBaseY,48,p);
                p.setColor(Color.argb(190,255,255,255));c.drawCircle(joyBaseX+joyX*30,joyBaseY+joyY*30,18,p);
                p.setColor(Color.argb(130,235,90,70));c.drawCircle(865,445,42,p);
                p.setColor(Color.WHITE);p.setTextSize(16);c.drawText("FIRE",842,450,p);
            }
            if(gameOver){
                p.setColor(Color.argb(190,0,0,0));c.drawRect(0,0,W,H,p);
                p.setColor(Color.WHITE);p.setTextSize(42);p.setTypeface(Typeface.DEFAULT_BOLD);
                c.drawText(status,W/2-105,H/2-8,p);
                p.setTextSize(19);p.setTypeface(Typeface.DEFAULT);c.drawText("TAP TO RESTART",W/2-85,H/2+35,p);
            }
            c.restore();postInvalidateDelayed(16);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            float scale=Math.min(getWidth()/(float)W,getHeight()/(float)H);
            float ox=(getWidth()-W*scale)/2,oy=(getHeight()-H*scale)/2;
            float x=(e.getX()-ox)/scale,y=(e.getY()-oy)/scale;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_MOVE){
                if(gameOver){resetTanks();return true;}
                if(action==MotionEvent.ACTION_DOWN && x>780 && y<70){manual=!manual;joyX=joyY=0;return true;}
                if(manual){
                    if(x<190 && y>340){float dx=x-joyBaseX,dy=y-joyBaseY;float d=Math.max(1,(float)Math.hypot(dx,dy));joyX=clamp(dx/d, -1,1);joyY=clamp(dy/d,-1,1);}
                    fireHeld=x>790 && y>360;
                }
                return true;
            }
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){joyX=joyY=0;fireHeld=false;return true;}
            return true;
        }
    }
}
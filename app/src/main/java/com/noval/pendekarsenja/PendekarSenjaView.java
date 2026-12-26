package com.noval.pendekarsenja;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Arena bela diri pseudo-3D dengan kontrol layar sentuh. */
public final class PendekarSenjaView extends View {
    private static final class Enemy {
        float x, z, hp, maxHp, stagger, cool, windup, flash;
        boolean boss, dead;
        Enemy(float x, float z, boolean boss) {
            this.x=x; this.z=z; this.boss=boss;
            hp=maxHp=boss?190:65;
            cool=0.8f;
        }
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Enemy> enemies = new ArrayList<>();
    private long lastFrame = 0;
    private boolean running = true;
    private float playerX, playerZ, playerHp, focus, face;
    private float moveX, moveY, joyOriginX, joyOriginY;
    private int movePointer=-1, guardPointer=-1;
    private boolean guard, heavy;
    private float attackT, attackCooldown, dodgeT, jumpT, duckT, hurtT;
    private float spawnWait, messageT, clock;
    private int wave, combo;
    private String message = "BERTAHANLAH";
    private boolean won;

    public PendekarSenjaView(Context context) {
        super(context);
        setFocusable(true);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        resetGame();
    }

    public void pauseGame() { running=false; }
    public void resumeGame() { running=true; lastFrame=0; postInvalidateOnAnimation(); }

    private void resetGame() {
        playerX=0; playerZ=0; playerHp=100; focus=0; face=0;
        attackT=attackCooldown=dodgeT=jumpT=duckT=hurtT=0;
        moveX=moveY=0; guard=false; heavy=false;
        wave=0; combo=0; won=false; spawnWait=0.8f;
        enemies.clear();
        message="BERTAHANLAH"; messageT=1.8f;
        spawnWave();
    }

    private void spawnWave() {
        wave++;
        int count = wave==3 ? 3 : wave+1;
        for (int i=0;i<count;i++) {
            boolean boss=wave==3 && i==0;
            float x=(i-(count-1)*0.5f)*2.15f;
            float z=5.5f+(i%2)*1.1f;
            enemies.add(new Enemy(x,z,boss));
        }
        say(wave==3 ? "GURU BESAR DATANG!" : "GELOMBANG "+wave);
    }

    private void say(String text) { message=text; messageT=1.5f; }

    private static float clamp(float v,float lo,float hi) {
        return Math.max(lo,Math.min(hi,v));
    }
    private static float dist(float ax,float az,float bx,float bz) {
        float dx=ax-bx,dz=az-bz;
        return (float)Math.sqrt(dx*dx+dz*dz);
    }

    private Enemy nearestEnemy() {
        Enemy best=null; float bd=99;
        for (Enemy e:enemies) if (!e.dead) {
            float d=dist(playerX,playerZ,e.x,e.z);
            if (d<bd) { bd=d; best=e; }
        }
        return best;
    }

    private void attack(boolean strong) {
        if (playerHp<=0 || won || attackCooldown>0 || dodgeT>0) return;
        heavy=strong;
        attackT=strong?0.42f:0.28f;
        attackCooldown=strong?0.72f:0.38f;
        combo++;
        say(strong?"SERANGAN BERAT!":(combo%4==0?"KOMBO!":"SERANG!"));
        Enemy target=nearestEnemy();
        if (target!=null) face=(float)Math.atan2(target.x-playerX,target.z-playerZ);
    }

    private void dodge() {
        if (playerHp<=0 || dodgeT>0) return;
        dodgeT=0.42f;
        if (Math.abs(moveX)+Math.abs(moveY)<0.12f) {
            Enemy e=nearestEnemy();
            if(e!=null) {
                float dx=playerX-e.x,dz=playerZ-e.z;
                float d=Math.max(0.01f,dist(playerX,playerZ,e.x,e.z));
                moveX=dx/d; moveY=dz/d;
            }
        }
        say("HINDAR!");
    }

    private void finishMove() {
        if (playerHp<=0 || won) return;
        Enemy target=nearestEnemy();
        if (target==null || dist(playerX,playerZ,target.x,target.z)>2.6f) {
            say("DEKATI LAWAN"); return;
        }
        if (target.stagger>=100 || focus>=100) {
            if (focus>=100) focus=0;
            target.hp-=target.boss?75:999;
            target.stagger=0;
            playerHp=Math.min(100,playerHp+12);
            say("TAKEDOWN!");
            if (target.hp<=0) target.dead=true;
        } else {
            say("ISI FOKUS / RUNTUHKAN LAWAN");
        }
    }

    private void update(float dt) {
        clock+=dt;
        messageT=Math.max(0,messageT-dt);
        attackCooldown=Math.max(0,attackCooldown-dt);
        dodgeT=Math.max(0,dodgeT-dt);
        jumpT=Math.max(0,jumpT-dt);
        duckT=Math.max(0,duckT-dt);
        hurtT=Math.max(0,hurtT-dt);
        if (playerHp<=0 || won) return;

        float speed=guard?1.6f:3.7f;
        float mx=moveX,my=moveY;
        float ml=(float)Math.sqrt(mx*mx+my*my);
        if(ml>1){mx/=ml;my/=ml;}
        if(dodgeT>0) {
            playerX+=mx*8.0f*dt;
            playerZ+=my*8.0f*dt;
        } else {
            playerX+=mx*speed*dt;
            playerZ+=my*speed*dt;
        }
        playerX=clamp(playerX,-7.5f,7.5f);
        playerZ=clamp(playerZ,-4.5f,6.5f);
        if(ml>0.08f && !guard) face=(float)Math.atan2(mx,-my);

        if(attackT>0) {
            attackT-=dt;
            if(attackT<=(heavy?0.22f:0.14f) && attackT+dt>(heavy?0.22f:0.14f)) {
                float damage=heavy?22:8;
                for(Enemy e:enemies) if(!e.dead) {
                    float d=dist(playerX,playerZ,e.x,e.z);
                    if(d<(heavy?2.45f:2.0f)) {
                        e.hp-=damage; e.stagger+=heavy?34:13; e.flash=0.16f;
                        focus=Math.min(100,focus+(heavy?9:5));
                        if(e.hp<=0) e.dead=true;
                        if(e.stagger>=100) say("LAWAN RUNTUH - TEKAN FINISH");
                    }
                }
            }
        }

        for(Enemy e:enemies) {
            if(e.dead) continue;
            e.flash=Math.max(0,e.flash-dt);
            e.stagger=Math.max(0,e.stagger-dt*4.5f);
            e.cool-=dt;
            float d=dist(playerX,playerZ,e.x,e.z);
            float dx=playerX-e.x,dz=playerZ-e.z;
            float len=Math.max(0.001f,d);
            if(e.windup>0) {
                e.windup-=dt;
                if(e.windup<=0 && d<2.15f) {
                    if(dodgeT>0 || (jumpT>0 && !e.boss) || duckT>0) {
                        focus=Math.min(100,focus+12); say("HINDAR SEMPURNA!");
                    } else if(guard) {
                        e.stagger+=18; focus=Math.min(100,focus+8); say("TANGKIS!");
                    } else {
                        playerHp=Math.max(0,playerHp-(e.boss?15:9));
                        hurtT=0.25f; say("TERKENA!");
                    }
                }
            } else if(e.stagger<100) {
                if(d>1.75f) {
                    float sp=e.boss?1.45f:1.8f;
                    e.x+=dx/len*sp*dt;
                    e.z+=dz/len*sp*dt;
                } else if(e.cool<=0) {
                    e.windup=e.boss?0.62f:0.48f;
                    e.cool=e.boss?1.15f:1.55f;
                    say(e.boss?"SERANGAN GURU!":"AWAS SERANGAN!");
                }
            }
        }
        Iterator<Enemy> it=enemies.iterator();
        while(it.hasNext()) if(it.next().dead) it.remove();

        if(enemies.isEmpty()) {
            if(wave>=3) { won=true; say("KEMENANGAN!"); }
            else {
                spawnWait-=dt;
                if(spawnWait<=0) { spawnWait=1.2f; spawnWave(); }
            }
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        long now=SystemClock.uptimeMillis();
        float dt=lastFrame==0?0.016f:Math.min(0.04f,(now-lastFrame)/1000f);
        lastFrame=now;
        if(running) update(dt);
        drawWorld(c);
        drawHud(c);
        drawControls(c);
        if(running) postInvalidateOnAnimation();
    }

    private void drawWorld(Canvas c) {
        float w=getWidth(),h=getHeight();
        p.setShader(new LinearGradient(0,0,0,h,Color.rgb(38,25,61),Color.rgb(221,112,68),Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p); p.setShader(null);

        // Siluet gunung dan cakrawala senja.
        p.setColor(Color.rgb(43,35,57));
        Path ridge=new Path(); ridge.moveTo(0,h*.47f);
        ridge.lineTo(w*.13f,h*.32f); ridge.lineTo(w*.25f,h*.43f);
        ridge.lineTo(w*.39f,h*.29f); ridge.lineTo(w*.53f,h*.44f);
        ridge.lineTo(w*.68f,h*.31f); ridge.lineTo(w*.82f,h*.43f);
        ridge.lineTo(w,h*.34f); ridge.lineTo(w,h*.58f); ridge.lineTo(0,h*.58f);
        ridge.close(); c.drawPath(ridge,p);

        // Lantai arena dengan perspektif.
        p.setColor(Color.rgb(94,76,70));
        Path floor=new Path(); floor.moveTo(w*.31f,h*.43f); floor.lineTo(w*.69f,h*.43f);
        floor.lineTo(w*1.18f,h); floor.lineTo(-w*.18f,h); floor.close(); c.drawPath(floor,p);
        for(int i=0;i<9;i++) {
            float t=i/8f;
            float y=h*(.46f+t*.54f);
            p.setColor(i%2==0?Color.rgb(120,94,79):Color.rgb(105,82,72));
            p.setStrokeWidth(1.2f);
            c.drawLine(w*(.32f-t*.52f),y,w*(.68f+t*.52f),y,p);
        }
        p.setColor(Color.rgb(158,121,88)); p.setStrokeWidth(2.2f);
        for(int i=0;i<=10;i++) {
            float x=w*(.32f+i*.036f);
            c.drawLine(w*.5f,h*.43f,x,h,p);
        }
        // Pilar arena.
        drawPillar(c,w*.20f,h*.42f,h*.52f);
        drawPillar(c,w*.80f,h*.42f,h*.52f);

        List<Object> order=new ArrayList<>();
        order.addAll(enemies);
        order.add(null); // pemain digambar paling dekat
        order.sort((a,b)->Float.compare(depthOf(b),depthOf(a)));
        for(Object obj:order) {
            if(obj==null) drawFighter(c,playerX,playerZ,0,false,playerHp/100f,guard,attackT>0,heavy);
            else {
                Enemy e=(Enemy)obj;
                drawFighter(c,e.x,e.z,e.boss?1:2,e.boss,e.hp/e.maxHp,false,e.windup>0,false);
                drawEnemyBar(c,e);
            }
        }
    }

    private float depthOf(Object obj) {
        if(obj==null) return 0;
        Enemy e=(Enemy)obj;
        return e.z-playerZ;
    }

    private void drawPillar(Canvas c,float x,float y,float height) {
        float pw=getHeight()*.045f;
        p.setColor(Color.rgb(77,42,45)); c.drawRect(x-pw,y-height,x+pw,y,p);
        p.setColor(Color.rgb(184,126,72)); c.drawRect(x-pw*.8f,y-height,x+pw*.8f,y-height+pw*.28f,p);
        p.setColor(Color.rgb(220,168,101)); c.drawRect(x-pw*1.25f,y-height-pw*.16f,x+pw*1.25f,y-height+pw*.05f,p);
        p.setColor(Color.rgb(49,31,43)); p.setStyle(Paint.Style.STROKE);
        c.drawRect(x-pw,y-height,x+pw,y,p); p.setStyle(Paint.Style.FILL);
    }

    private void drawFighter(Canvas c,float x,float z,int kind,boolean boss,float health,
                             boolean blocking,boolean attacking,boolean strong) {
        float h=getHeight(),w=getWidth();
        float depth=7.2f+z-playerZ;
        float unit=h/(depth*1.55f);
        float sx=w*.5f+(x-playerX)*unit*1.05f;
        float sy=h*.79f-(z-playerZ)*unit*.88f;
        float size=unit*(boss?1.22f:1f);
        if(sy<h*.39f || sy>h*1.05f) return;

        p.setColor(Color.argb(80,0,0,0));
        c.drawOval(sx-size*.42f,sy-size*.08f,sx+size*.42f,sy+size*.10f,p);
        int shirt=kind==0?Color.rgb(33,155,183):(boss?Color.rgb(116,45,143):Color.rgb(176,58,48));
        if(health<=0) shirt=Color.GRAY;
        if(attacking) shirt=Color.rgb(215,100,47);
        float thick=Math.max(3.5f,size*.14f);
        p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(thick);
        // Kaki dan tubuh.
        p.setColor(Color.rgb(40,35,49));
        c.drawLine(sx-size*.10f,sy-size*.48f,sx-size*.22f,sy,p);
        c.drawLine(sx+size*.10f,sy-size*.48f,sx+size*.22f,sy,p);
        p.setColor(shirt);
        c.drawLine(sx,sy-size*1.35f,sx,sy-size*.42f,p);
        // Lengan.
        p.setStrokeWidth(thick*.82f);
        if(blocking) {
            c.drawLine(sx,sy-size*1.22f,sx-size*.35f,sy-size*1.05f,p);
            c.drawLine(sx,sy-size*1.22f,sx+size*.35f,sy-size*1.05f,p);
        } else if(attacking) {
            float reach=strong?size*.80f:size*.62f;
            c.drawLine(sx,sy-size*1.18f,sx+reach,sy-size*.98f,p);
            c.drawLine(sx,sy-size*1.18f,sx-size*.34f,sy-size*.95f,p);
        } else {
            c.drawLine(sx,sy-size*1.18f,sx-size*.38f,sy-size*.75f,p);
            c.drawLine(sx,sy-size*1.18f,sx+size*.38f,sy-size*.75f,p);
        }
        p.setColor(Color.rgb(229,183,139));
        c.drawCircle(sx,sy-size*1.55f,size*.22f,p);
        // Ikat kepala dan garis wajah.
        p.setColor(kind==0?Color.rgb(244,190,94):Color.rgb(54,30,42));
        c.drawRect(sx-size*.22f,sy-size*1.75f,sx+size*.22f,sy-size*1.62f,p);
        if(attacking) {
            p.setColor(Color.rgb(255,224,136)); p.setStrokeWidth(Math.max(2,size*.045f));
            c.drawLine(sx-size*.3f,sy-size*.95f,sx+size*.55f,sy-size*.82f,p);
        }
        if(kind==0 && hurtT>0) {
            p.setColor(Color.WHITE); c.drawCircle(sx+size*.18f,sy-size*1.5f,size*.045f,p);
        }
    }

    private void drawEnemyBar(Canvas c,Enemy e) {
        float depth=7.2f+e.z-playerZ,unit=getHeight()/(depth*1.55f);
        float sx=getWidth()*.5f+(e.x-playerX)*unit*1.05f;
        float sy=getHeight()*.79f-(e.z-playerZ)*unit*.88f-unit*1.95f;
        float bw=unit*(e.boss?1.5f:1.15f);
        if(sy<0||sy>getHeight()) return;
        p.setColor(Color.argb(170,15,12,22)); c.drawRect(sx-bw/2,sy,sx+bw/2,sy+5,p);
        p.setColor(e.boss?Color.rgb(190,80,220):Color.rgb(225,65,60));
        c.drawRect(sx-bw/2,sy,sx-bw/2+bw*clamp(e.hp/e.maxHp,0,1),sy+5,p);
        if(e.stagger>=100) {
            p.setColor(Color.YELLOW); p.setTextSize(Math.max(10,getHeight()*.025f));
            c.drawText("RUNTUH",sx-bw/2,sy-5,p);
        }
    }

    private void bar(Canvas c,float x,float y,float width,float height,float value,int color) {
        p.setColor(Color.argb(175,12,10,20)); c.drawRoundRect(x,y,x+width,y+height,height*.45f,height*.45f,p);
        p.setColor(color);
        c.drawRoundRect(x,y,x+width*clamp(value,0,1),y+height,height*.45f,height*.45f,p);
    }

    private void drawHud(Canvas c) {
        float w=getWidth(),h=getHeight();
        p.setColor(Color.WHITE); p.setTextSize(h*.035f); p.setFakeBoldText(true);
        c.drawText("NYAWA",h*.04f,h*.065f,p);
        bar(c,h*.04f,h*.085f,h*.38f,h*.026f,playerHp/100f,Color.rgb(70,205,117));
        p.setFakeBoldText(false); p.setTextSize(h*.027f);
        c.drawText("FOKUS",h*.04f,h*.16f,p);
        bar(c,h*.04f,h*.175f,h*.27f,h*.018f,focus/100f,Color.rgb(77,174,247));
        p.setTextSize(h*.032f); p.setFakeBoldText(true);
        c.drawText("GELOMBANG "+wave+"/3",w-h*.34f,h*.075f,p);
        p.setFakeBoldText(false);
        if(messageT>0) {
            p.setTextSize(h*.065f); p.setFakeBoldText(true);
            p.setColor(Color.rgb(255,232,193));
            c.drawText(message,(w-p.measureText(message))*.5f,h*.25f,p);
        }
        if(playerHp<=0 || won) {
            p.setColor(Color.argb(190,10,8,18)); c.drawRect(0,0,w,h,p);
            String title=won?"KAMU MENANG!":"KAMU TUMBANG";
            p.setColor(Color.WHITE); p.setTextSize(h*.09f); p.setFakeBoldText(true);
            c.drawText(title,(w-p.measureText(title))*.5f,h*.47f,p);
            p.setTextSize(h*.035f); p.setFakeBoldText(false);
            String sub="Tekan tombol ULANG untuk bermain lagi";
            c.drawText(sub,(w-p.measureText(sub))*.5f,h*.56f,p);
        }
    }

    private RectF button(String id) {
        float h=getHeight(),r=h*.083f,gap=r*.30f;
        float x1=getWidth()-r*1.35f, x2=getWidth()-r*3.45f, x3=getWidth()-r*5.55f;
        float y1=h-r*1.28f, y2=h-r*3.35f, y3=h-r*5.40f;
        float x=x1,y=y1;
        switch(id) {
            case "PUKUL": x=x1;y=y2;break;
            case "BERAT": x=x2;y=y2;break;
            case "HINDAR": x=x3;y=y2;break;
            case "TANGKIS": x=x1;y=y1;break;
            case "LOMPAT": x=x2;y=y1;break;
            case "TUNDUK": x=x3;y=y1;break;
            case "FINISH": x=x1;y=y3;break;
            case "ULANG": x=getWidth()-h*.20f;y=h*.14f;r=h*.052f;break;
        }
        return new RectF(x-r,y-r,x+r,y+r);
    }

    private void drawButton(Canvas c,String label,String id,int color) {
        RectF b=button(id);
        p.setColor(Color.argb(125,10,9,22)); c.drawCircle(b.centerX(),b.centerY(),b.width()*.52f,p);
        p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2,getHeight()*.006f));
        c.drawCircle(b.centerX(),b.centerY(),b.width()*.48f,p); p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
        p.setTextSize(getHeight()*(label.length()>6?.021f:.026f));
        c.drawText(label,b.centerX(),b.centerY()+p.getTextSize()*.35f,p);
        p.setTextAlign(Paint.Align.LEFT); p.setFakeBoldText(false);
    }

    private void drawControls(Canvas c) {
        float h=getHeight(),r=h*.12f,cx=h*.21f,cy=h*.77f;
        p.setColor(Color.argb(65,255,255,255)); c.drawCircle(cx,cy,r,p);
        p.setColor(Color.argb(110,255,255,255)); c.drawCircle(cx+moveX*r*.65f,cy+moveY*r*.65f,r*.42f,p);
        drawButton(c,"PUKUL","PUKUL",Color.rgb(80,190,220));
        drawButton(c,"BERAT","BERAT",Color.rgb(240,157,75));
        drawButton(c,"HINDAR","HINDAR",Color.rgb(105,190,245));
        drawButton(c,"TANGKIS","TANGKIS",Color.rgb(90,210,145));
        drawButton(c,"LOMPAT","LOMPAT",Color.rgb(190,160,245));
        drawButton(c,"TUNDUK","TUNDUK",Color.rgb(226,207,119));
        drawButton(c,"FINISH","FINISH",Color.rgb(232,90,90));
        drawButton(c,"ULANG","ULANG",Color.rgb(210,210,220));
    }

    private String hitButton(float x,float y) {
        String[] ids={"PUKUL","BERAT","HINDAR","TANGKIS","LOMPAT","TUNDUK","FINISH","ULANG"};
        for(String id:ids) if(button(id).contains(x,y)) return id;
        return null;
    }

    private void beginTouch(int id,float x,float y) {
        if(x<getWidth()*.43f && y>getHeight()*.35f && movePointer==-1) {
            movePointer=id; joyOriginX=x; joyOriginY=y; setJoystick(x,y); return;
        }
        String b=hitButton(x,y);
        if(b==null) return;
        switch(b) {
            case "PUKUL": attack(false); break;
            case "BERAT": attack(true); break;
            case "HINDAR": dodge(); break;
            case "TANGKIS": guard=true; guardPointer=id; break;
            case "LOMPAT": jumpT=.48f; say("LOMPAT!"); break;
            case "TUNDUK": duckT=.48f; say("TUNDUK!"); break;
            case "FINISH": finishMove(); break;
            case "ULANG": resetGame(); break;
        }
    }

    private void setJoystick(float x,float y) {
        float radius=getHeight()*.12f;
        moveX=clamp((x-joyOriginX)/radius,-1,1);
        moveY=clamp((y-joyOriginY)/radius,-1,1);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action=event.getActionMasked();
        int index=event.getActionIndex();
        int id=event.getPointerId(index);
        if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN) {
            beginTouch(id,event.getX(index),event.getY(index));
            invalidate(); return true;
        }
        if(action==MotionEvent.ACTION_MOVE) {
            for(int i=0;i<event.getPointerCount();i++) {
                int pid=event.getPointerId(i);
                if(pid==movePointer) setJoystick(event.getX(i),event.getY(i));
            }
            invalidate(); return true;
        }
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP || action==MotionEvent.ACTION_CANCEL) {
            if(id==movePointer) { movePointer=-1; moveX=moveY=0; }
            if(id==guardPointer) { guardPointer=-1; guard=false; }
            invalidate(); return true;
        }
        return true;
    }
}

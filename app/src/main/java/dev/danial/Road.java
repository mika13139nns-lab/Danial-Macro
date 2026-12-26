package dev.danial;

import static java.lang.Math.*;
import java.util.ArrayList;

/** One instance per projection. Coordinates are normalized to 160 columns. */
public final class Road {
    private int[] pixels;
    private int height, mid, row, lastSignature, good, missed;
    private double cx,cy,angle,rate=4.5;
    private long observed, changed, lastTurn;
    private int preferred=1;
    public int state, direction, duration, count, keyY;
    public boolean moving, nitro;
    private long boostAfter;
    private int pursuit;
    public void committed(long now, int side, int ms){
        lastTurn=now; preferred=side;
        if(ms>=380)boostAfter=now+ms+1100;
    }
    private static final class Car {
        double x,y,vx,vy,dist,rank;
        int n=1;
        Car(double x,double y){this.x=x;this.y=y;}
    }
    private ArrayList<Car> prior=new ArrayList<>();
    private final ArrayList<Car> cars=new ArrayList<>();
    private int at(int x,int y){return pixels[y*160+x];}
    private static int r(int c){return (c>>>16)&255;}
    private static int g(int c){return (c>>>8)&255;}
    private static int b(int c){return c&255;}
    private static boolean white(int c){return r(c)>145 && g(c)>145 && b(c)>152;}
    private static boolean gold(int c){
        return r(c)>=159 && g(c)>104 && r(c)-b(c)>68 && g(c)-b(c)>28 && g(c)-r(c)<15;
    }
    private int locate(int start){
        int best=0,n=0,sy=0,lines=0;
        for(int y=(int)(height*.72);y<=height*.95;y++){
            int hits=0;
            for(int x=start;x<start+11;x++) if(white(at(x,y)))hits++;
            if(hits>0){n+=hits;sy+=hits*y;lines++;continue;}
            if(n>=6 && n<=42 && lines>=3 && lines<=13){
                int v=(sy+n/2)/n;
                if(abs(v-height*.858)<abs(best-height*.858))best=v;
            }
            n=sy=lines=0;
        }
        return best;
    }
    private int arrow(int start){
        int w=0,z=0;
        for(int y=row-6;y<=row+6;y++)for(int x=start;x<start+11;x++){
            int c=at(x,y);
            if(white(c)) w++; else if(gold(c)) z++;
        }
        return z>84?2:(w>=6&&w<=43?1:0);
    }
    private int hud(){
        if(row==0){
            int a=locate(21),b=locate(128);
            if(a==0 || b==0 || abs(a-b)>3)return 0;
            row=(a+b+1)/2;
        }
        int a=arrow(21),b=arrow(128);
        if(a==0||b==0||a+b>3)return 0;
        int marks=0,digits=0;
        for(int x=65;x<92;x++)for(int y=row-12;y<=row-5;y++)
            if(gold(at(x,y))) marks++;
        for(int x=67;x<94;x++)for(int y=row-4;y<=row+5;y++)
            if(white(at(x,y))||gold(at(x,y)))digits++;
        if(marks<4||marks>135||digits<8||digits>146)return 0;
        return a+b-1;
    }
    private boolean player(double dt){
        double x0=79.5,y0=mid,xx=0,xy=0,yy=0;
        for(int pass=0;pass<3;pass++){
            int n=0,sx=0,sy=0;
            xx=xy=yy=0;
            for(int y=mid-19;y<=mid+19;y++)for(int x=61;x<=98;x++){
                double dx=x-x0,dy=y-y0;
                if(dx*dx+dy*dy>(pass==0?285:121)||!gold(at(x,y)))continue;
                sx+=x;sy+=y;n++;xx+=dx*dx;xy+=dx*dy;yy+=dy*dy;
            }
            if(n<28||n>250)return false;
            x0=(double)sx/n;y0=(double)sy/n;
            xx/=n;yy/=n;xy/=n;
        }
        if(xx+yy<10 || hypot(xx-yy,2*xy)<3 || hypot(x0-79.5,y0-mid)>13)return false;
        double a=atan2(2*xy,xx-yy)/2,ux=cos(a),uy=sin(a);
        double vote=.65*((79.5-x0)*ux+(mid-y0)*uy);
        for(int y=mid-20;y<=mid+20;y++)for(int x=60;x<=99;x++){
            int c=at(x,y);
            double dx=x-x0,dy=y-y0,d=dx*ux+dy*uy;
            if(abs(d)<5 || abs(d)>13 || abs(dy*ux-dx*uy)>5)continue;
            if(r(c)>124 && r(c)-g(c)>58 && r(c)-b(c)>45 && g(c)<143)vote-=signum(d);
            else if(white(c)&&abs(d)<10)vote+=signum(d)*.55;
        }
        if(dt>0 && dt<.19)vote+=9*cos(a-angle);
        if(vote<0)a+=PI;
        if(dt>0 && dt<.15 && cos(a-angle)<-.5)a+=PI;
        angle=a;cx=x0-cos(a);cy=y0-sin(a);
        return true;
    }
    private int detect(double dt,double oldAngle){
        ArrayList<Car> groups=new ArrayList<>();
        int sig=1;
        int range=min(96,(int)(height*.27));
        for(int y=mid-range;y<=mid+range;y+=3)for(int x=3;x<=156;x+=3){
            int c=at(x,y);
            sig=31*sig+(c&0xf0f0f0);
            if(!((b(c)>168&&r(c)>119&&g(c)>119&&b(c)>r(c)-40)||
                (r(c)>165&&g(c)>165&&b(c)>145&&r(c)-b(c)<44)))continue;
            boolean found=false;
            for(Car p:groups){
                double dx=x-p.x,dy=y-p.y;
                if(dx*dx+dy*dy<105){
                    p.n++;p.x+=dx/p.n;p.y+=dy/p.n;found=true;break;
                }
            }
            if(!found && groups.size()<48)groups.add(new Car(x,y));
        }
        Car[] sector=new Car[8];
        cars.clear();
        double ca=cos(angle),sa=sin(angle);
        for(Car p:groups){
            double x=p.x-cx,y=p.y-cy,d=hypot(x,y);
            if(d<=10 || d>105 || p.n>31)continue;
            int blue=0,core=0;
            for(int j=(int)p.y-9;j<=p.y+9;j+=2)for(int i=max(0,(int)p.x-9);i<160&&i<=p.x+9;i+=2){
                int c=at(i,j);
                if(b(c)>132 && b(c)-r(c)>43 && b(c)-g(c)>15){
                    blue++;if(abs(i-p.x)<6 && abs(j-p.y)<6)core++;
                }
            }
            double lateral=abs(y*ca-x*sa);
            boolean front=x*ca+y*sa>8 && lateral<24;
            if(p.n<3 && core<6 || d<18&&lateral<6&&core<5)continue;
            if(blue<2 && (abs(p.y-mid)>72 || (p.n<5&&!front)))continue;
            p.rank=d-(front?14:0)+(blue<2?20:0);
            p.x=x;p.y=y;p.dist=d;p.vx=-106*x/d;p.vy=-106*y/d;
            int k=((int)round(atan2(y,x)*4/PI)+8)%8;
            if(sector[k]==null || p.rank<sector[k].rank)sector[k]=p;
            cars.add(p);
        }
        for(Car p:sector)if(p!=null)p.rank-=125;
        cars.sort((u,v)->Double.compare(u.rank,v.rank));
        while(cars.size()>8)cars.remove(cars.size()-1);
        if(dt>.012 && dt<.23){
            double mx=54*dt*(ca+cos(oldAngle)),my=54*dt*(sa+sin(oldAngle));
            for(Car p:cars){
                Car match=null;double best=7+dt*80;
                for(Car q:prior){
                    double dist=hypot(p.x+mx-q.x-dt*q.vx,p.y+my-q.y-dt*q.vy);
                    if(dist<best){best=dist;match=q;}
                }
                if(match!=null){
                    prior.remove(match);
                    double vx=.45*(p.x+mx-match.x)/dt+.3*match.vx+.25*p.vx;
                    double vy=.45*(p.y+my-match.y)/dt+.3*match.vy+.25*p.vy;
                    double factor=max(1,hypot(vx,vy)/145);
                    p.vx=vx/factor;p.vy=vy/factor;
                }
            }
        }
        prior=new ArrayList<>(cars);
        count=cars.size();
        return sig;
    }
    // Compare both the arc and the path after release. Predict the pursuers
    // with finite turning speed, then solve again when a new frame arrives.
    private final double[] xs=new double[8],ys=new double[8],vx=new double[8],vy=new double[8];
    private double risk(int dir,int degrees,int held,double latency){
        double seconds=toRadians(degrees)/rate;
        double a=angle,x=0,y=0,cost=.004*degrees,peak=0,trap=0;
        if(dir!=0 && held!=0 && dir!=held)cost+=3;
        for(int i=0;i<count;i++){
            Car p=cars.get(i);
            xs[i]=p.x+latency*(p.vx-108*cos(a));
            ys[i]=p.y+latency*(p.vy-108*sin(a));
            vx[i]=p.vx;vy[i]=p.vy;
        }
        final double dt=.05;
        for(int k=0;k<(int)ceil((2*PI/rate+.35)/dt);k++){
            double turn=min(dt,max(0,seconds-k*dt)), da=turn*dir*rate;
            double v=seconds>=.38 ? 132 : 110;
            x+=92*turn*cos(a+da*.5)+(dt-turn)*v*cos(a+da);
            y+=92*turn*sin(a+da*.5)+(dt-turn)*v*sin(a+da);
            a+=da;
            double decay=1/(1+.08*k);
            for(int i=0;i<count;i++){
                xs[i]+=vx[i]*dt;ys[i]+=vy[i]*dt;
                double dx=x-xs[i],dy=y-ys[i],d=sqrt(dx*dx+dy*dy);
                double force=2.2/max(12,d);
                vx[i]=.982*vx[i]+force*dx;vy[i]=.982*vy[i]+force*dy;
                if(k*dt>=seconds && k*dt<seconds+.25 && d<70 && dx*cos(a)+dy*sin(a)<0)
                    cost+=.02*(70-d);
                if(k==Math.ceil(seconds/dt) && d<95 && dx*cos(a)+dy*sin(a)<0)cost+=.14*(95-d);
                if(d<40)cost+=decay*.016*(40-d)*(40-d);
                if(d<21)peak=max(peak,decay*(800+3*(21-d)*(21-d)));
                if(d>33 && k<12)for(int j=0;j<i;j++){
                    double du=xs[i]-xs[j],dv=ys[i]-ys[j];
                    if(du*du+dv*dv<225 && hypot(cars.get(i).x-cars.get(j).x,cars.get(i).y-cars.get(j).y)>21)
                        trap=max(trap,1.8*decay);
                }
            }
        }
        return cost+peak-trap;
    }
    private void plan(long now,int held,double latency){
        int rear=0;boolean urgent=false, closing=false;
        for(Car c:cars){
            if(c.dist<85 && c.x*cos(angle)+c.y*sin(angle)<-9)rear++;
            if(c.dist<36)urgent=true;
            double back=-(c.x*cos(angle)+c.y*sin(angle));
            double lateral=abs(c.y*cos(angle)-c.x*sin(angle));
            double approach=c.vx*cos(angle)+c.vy*sin(angle)-108;
            if(back>17 && back<74 && lateral<min(28,back*.68) &&
                (approach>1 || back<48))closing=true;
        }
        pursuit=closing?min(4,pursuit+1):0;
        if(held!=0)return;
        boolean boost=pursuit>=2 && now>=boostAfter && now-lastTurn>55;
        boolean bend=rear>0 && now-lastTurn>(rear>=2?600:950);
        if(count==0)return;
        double straight=risk(0,0,held,latency);
        if(straight<.3 && !bend && !urgent && !boost)return;
        double best=straight+(boost?12:bend?5:0);
        int target=0;
        for(int pass=0;pass<2;pass++){
            int side=pass==0?preferred:-preferred;
            for(int deg=10;deg<=360;deg+=10){
                double score=risk(side,deg,held,latency);
                if(boost && toRadians(deg)/rate>=.38)score-=8;
                if(bend && deg<42)score+=(42-deg)*.13;
                if(urgent && deg>=90 && deg<=120)score-=2;
                if(deg==180)score-=.45;
                if(side!=preferred && now-lastTurn<350)score+=1.2;
                if(score+.04<best){best=score;direction=side;target=deg;}
            }
        }
        if(direction==0)return;
        int middle=target;
        for(int deg=max(1,middle-9);deg<=min(360,middle+9);deg++){
            double score=risk(direction,deg,held,latency);
            if(boost && toRadians(deg)/rate>=.38)score-=8;
                if(bend && deg<42)score+=(42-deg)*.13;
            if(urgent && deg>=90 && deg<=120)score-=2;
                if(deg==180)score-=.45;
            if(direction!=preferred && now-lastTurn<350)score+=1.2;
            if(score<best){target=deg;best=score;}
        }
        duration=max(4,(int)round(1000*toRadians(target)/rate));
        nitro=boost && duration>=380;
    }
    // state: 0 waiting for controls, 1 waiting for car, 2 stationary,
    // 3 live, 4 manual input. Never reuse the previous steering decision.
    public void update(int[] frame,int h,long now,int held,int age){
        state=direction=duration=count=0;
        moving=nitro=false;
        if(h<245||h>400 || frame.length<160*h)return;
        if(h!=height||now-observed>300){row=good=pursuit=0;prior.clear();}
        pixels=frame;height=h;mid=(int)round(h*.526);
        int mode=hud();
        if(mode==0){
            pursuit=0;
            if(++missed>=2)row=0;
            good=0;prior.clear();return;
        }
        missed=0;keyY=row;
        if(mode==2 && held==0){state=4;good=0;return;}
        state=1;
        double dt=(now-observed)*.001,old=angle;
        if(!player(good>0?dt:0)){pursuit=good=0;prior.clear();return;}
        if(held!=0 && dt>.02 && dt<.14){
            double measured=held*atan2(sin(angle-old),cos(angle-old))/dt;
            if(measured>3.4 && measured<6.0)rate=.93*rate+.07*measured;
        }
        int sig=detect(good>0?dt:0,old);
        state=2;
        if(good++==0){lastSignature=sig;observed=changed=lastTurn=now;return;}
        if(sig==lastSignature){if(now-changed>190)good=0;return;}
        lastSignature=sig;observed=changed=now;moving=true;state=3;
        plan(now,held,min(.125,max(.02,age*.001+.025)));
    }
}

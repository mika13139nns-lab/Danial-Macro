package dev.danial;

import static java.lang.Math.*;
import java.util.ArrayList;

/** One instance per projection. Coordinates are normalized to 160 columns. */
public final class Road {
    private static final int[] SIDES={-1,1};
    private int[] pixels;
    private int height, mid, row, lastSignature, good, missed;
    private double cx,cy,angle,rate=4.5;
    private long observed, changed, lastTurn;
    private int preferred=1,streak;
    public int state, direction, duration, count, keyY;
    public boolean moving, nitro;
    private int litSide, lastHeld;
    private long releaseBy;
    private long boostAfter;
    private int pursuit;
    public boolean frontal, bait;
    private long lureAfter;
    public boolean inNitro(){return boosted;}
    private long straightUntil;
    private final long[] ends=new long[32];
    private final int[] commands=new int[32];
    private int cursor;
    public void committed(long now,int side,int ms){
        streak=side==preferred && now-lastTurn<950?min(8,streak+1):1;
        lastTurn=now;preferred=side;
        lastHeld=side;releaseBy=now+ms+135;
        lureAfter=now+ms+950;
        ends[cursor]=now+ms;
        commands[cursor]=side*ms;
        cursor=(cursor+1)%ends.length;
        if(ms>=380)boostAfter=now+ms+1550;
        straightUntil=now+ms+(ms>=380?400:130);
    }
    // Count actual accepted steering time, not the number of camera frames.
    private int remaining(long now,int side){
        int total=0,signed=0;
        for(int i=0;i<ends.length;i++){
            int t=min(abs(commands[i]),(int)min(2000L,max(0L,ends[i]-(now-1650))));
            total+=t;
            signed+=commands[i]<0?-t:t;
        }
        return min(750-total,530-side*signed);
    }
    // Immutable copy for the script. Positions are relative to the player
    // in the same 160-column coordinates as the detector.
    public double[] geometry(long now){
        if(state!=3)return new double[0];
        double[] out=new double[8+cars.size()*2];
        out[0]=cx;out[1]=cy;out[2]=angle;out[3]=rate;
        out[4]=height;
        out[5]=remaining(now,-1);out[6]=remaining(now,1);
        out[7]=now>=boostAfter && !boosted && !frontal ? 1:0;
        int i=8;
        for(Car c:cars){out[i++]=c.x;out[i++]=c.y;}
        return out;
    }
    private static final class Car {
        double x,y,vx,vy,dist,rank;
        int seen=1;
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
    private double weakTime;
    private boolean boosted;
    private double speed(){return boosted?155:108;}
    private static boolean cyan(int c){
        return b(c)>=155 && g(c)>=132 && b(c)-r(c)>38 && g(c)-r(c)>18;
    }
    private int hud(){
        boosted=false;
        if(row==0){
            int a=locate(21),b=locate(128);
            if(a==0 && b==0)return 0;
            if(a>0 && b>0 && abs(a-b)>3)return 0;
            row=a==0?b:b==0?a:(a+b+1)/2;
        }
        int a=arrow(21),b=arrow(128);
        if(a==0||b==0||a+b>3)return 0;
        int marks=0,digits=0,turbo=0;
        for(int x=65;x<92;x++)for(int y=row-12;y<=row-5;y++)
            if(gold(at(x,y))) marks++;
            else if(cyan(at(x,y))) turbo++;
        // Nitro changes both the speed bar and the numbers to cyan.
        boosted=turbo>=9 && turbo>marks*2;
        for(int x=67;x<94;x++)for(int y=row-4;y<=row+5;y++)
            if(white(at(x,y))||gold(at(x,y))||(boosted&&cyan(at(x,y))))digits++;
        if((marks<4&&!boosted)||marks>135||turbo>145||digits<8||digits>155)return 0;
        litSide=a==2?-1:b==2?1:0;
        return a+b-1;
    }
    private boolean player(double dt,int held){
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
        if(xx+yy<10 || hypot(x0-79.5,y0-mid)>13)return false;
        // Glare can erase the long axis. With a visible gold body, bridge
        // at most 100 ms using the previous heading and the actual button.
        if(hypot(xx-yy,2*xy)<3){
            if(dt<=0 || dt>=.1 || weakTime+dt>.105)return false;
            weakTime+=dt;
            angle+=held*rate*dt;
            cx=x0-cos(angle);cy=y0-sin(angle);
            return true;
        }
        weakTime=0;
        double a=atan2(2*xy,xx-yy)/2,ux=cos(a),uy=sin(a);
        double vote=1.5*((79.5-x0)*ux+(mid-y0)*uy);
        for(int y=mid-20;y<=mid+20;y++)for(int x=60;x<=99;x++){
            int c=at(x,y);
            double dx=x-x0,dy=y-y0,d=dx*ux+dy*uy;
            if(abs(d)<5 || abs(d)>13 || abs(dy*ux-dx*uy)>5)continue;
            if(r(c)>124 && r(c)-g(c)>58 && r(c)-b(c)>45 && g(c)<143)vote-=signum(d);
            else if(white(c)&&abs(d)<10)vote+=signum(d)*.55;
        }
        if(vote<0)a+=PI;
        // The major axis has two possible directions. Reject an instantaneous
        // flip or a noisy jump when the car overlaps a road marking.
        if(dt>0 && dt<.18){
            double expected=angle+held*rate*dt;
            if(cos(a-expected)<0)a+=PI;
            double error=atan2(sin(a-expected),cos(a-expected));
            a=expected+max(-.19,min(.19,.62*error));
        }
        angle=a;cx=x0-cos(a);cy=y0-sin(a);
        return true;
    }
    private int detect(double dt,double oldAngle){
        ArrayList<Car> groups=new ArrayList<>();
        int sig=1;
        // Scan up to the score area. The speed bar below the car stays excluded.
        int range=min(111,(int)(height*.289));
        int top=mid-range-2*(int)(height*.024);
        for(int y=top;y<=mid+range;y+=2)for(int x=1;x<160;x+=2){
            int c=at(x,y);
            sig=31*sig+(c&0xf0f0f0);
            if(!((b(c)>168&&r(c)>119&&g(c)>119&&b(c)>r(c)-40)||
                (r(c)>165&&g(c)>165&&b(c)>145&&r(c)-b(c)<44)))continue;
            boolean found=false;
            for(Car p:groups){
                double dx=x-p.x,dy=y-p.y;
                if(dx*dx+dy*dy<121){
                    p.n++;p.x+=dx/p.n;p.y+=dy/p.n;found=true;break;
                }
            }
            if(!found && groups.size()<80)groups.add(new Car(x,y));
        }
        Car[] sector=new Car[8];
        cars.clear();
        double ca=cos(angle),sa=sin(angle);
        for(Car p:groups){
            double x=p.x-cx,y=p.y-cy,d=hypot(x,y);
            if(d<=11 || d>132 || p.n<2 || p.n>62)continue;
            int blue=0,red=0,white=0,bright=0,reflection=0,beacon=0;
            double sx=0,sy=0;
            for(int j=(int)p.y-7;j<=p.y+7;j++)for(int i=max(0,(int)p.x-7);i<160&&i<=p.x+7;i++){
                int c=at(i,j);
                if(b(c)>140 && b(c)-r(c)>43 && b(c)-g(c)>15)blue++;
                if(r(c)>127 && r(c)-g(c)>31 && r(c)-b(c)>-38)red++;
                if(gold(c))reflection++;
                if((b(c)>155 && b(c)-r(c)>68 && b(c)-g(c)>23) ||
                    (r(c)>150 && r(c)-g(c)>53 && r(c)-b(c)>-20))beacon++;
                if(white(c))white++;
                if(b(c)>168 && r(c)>119 && g(c)>119){bright++;sx+=i;sy+=j;}
            }
            // Require a compact vehicle body in addition to a blue or red
            // beacon. Single roadside lamps and the player's beams are common.
            boolean edge=p.x<7 || p.x>152;
            if(white<(edge?6:11) || bright<(edge?9:17) || bright>155)continue;
            if(blue<9 && red<6 && white<30)continue;
            // Ignore score text and the gold bonus banner in the extended region.
            if(p.y<mid-range && (beacon<7 || reflection>10))continue;
            if(reflection>28 || (d<19 && red<5 && blue<45))continue;
            x=sx/bright-cx;y=sy/bright-cy;d=hypot(x,y);
            if(d<11)continue;
            boolean duplicate=false;
            for(Car q:cars)if(hypot(q.x-x,q.y-y)<12){duplicate=true;break;}
            if(duplicate)continue;
            double lateral=abs(y*ca-x*sa);
            boolean front=x*ca+y*sa>5 && lateral<32;
            p.rank=d-(front?46:0)+(blue<9 && red<6?22:0);
            p.x=x;p.y=y;p.dist=d;p.vx=-106*x/d;p.vy=-106*y/d;
            int k=((int)round(atan2(y,x)*4/PI)+8)%8;
            if(sector[k]==null || p.rank<sector[k].rank)sector[k]=p;
            cars.add(p);
        }
        for(Car p:sector)if(p!=null)p.rank-=125;
        cars.sort((u,v)->Double.compare(u.rank,v.rank));
        while(cars.size()>8)cars.remove(cars.size()-1);
        if(dt>.012 && dt<.23){
            double mx=speed()*.5*dt*(ca+cos(oldAngle)),my=speed()*.5*dt*(sa+sin(oldAngle));
            for(Car p:cars){
                Car match=null;double best=7+dt*80;
                for(Car q:prior){
                    double dist=hypot(p.x+mx-q.x-dt*q.vx,p.y+my-q.y-dt*q.vy);
                    if(dist<best){best=dist;match=q;}
                }
                if(match!=null){
                    prior.remove(match);
                    p.seen=min(20,match.seen+1);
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
    // Compare short-term clearance on both sides. A collision now has
    // priority over the predicted position of a pursuer much later.
    private double risk(int dir,double seconds,double delay){
        double cost=seconds*3,peak=0;
        double a=angle,x=0,y=0;
        final double dt=.04;
        for(int k=1;k<=17;k++){
            double t=k*dt;
            double turn=min(dt,max(0,seconds-(t-dt)));
            double da=turn*dir*rate;
            double v=boosted||seconds>=.38?155:110;
            x+=(boosted?129:92)*turn*cos(a+da*.5)+(dt-turn)*v*cos(a+da);
            y+=(boosted?129:92)*turn*sin(a+da*.5)+(dt-turn)*v*sin(a+da);
            a+=da;
            double weight=1/(1+3*t);
            for(Car p:cars){
                double dx=p.x+(t+delay)*p.vx-delay*speed()*cos(angle)-x;
                double dy=p.y+(t+delay)*p.vy-delay*speed()*sin(angle)-y;
                double d2=dx*dx+dy*dy;
                if(d2>=42*42)continue;
                double d=sqrt(d2);
                double mult=frontal && p.x*cos(angle)+p.y*sin(angle)<-8?.32:1;
                cost+=weight*mult*.011*(42-d)*(42-d);
                if(d<20)peak=max(peak,weight*mult*(500+5*(20-d)*(20-d)));
            }
        }
        return cost+peak;
    }
    // Forecast each pursuer against the candidate player path. The first
    // 100 ms includes reaction time. After that a police car can redirect
    // only part of its velocity per step. Keep all tracks in the safety
    // check even after a predicted contact: a crash is never guaranteed.
    private final double[] px=new double[8],py=new double[8],vx=new double[8],vy=new double[8];
    private final boolean[] tracked=new boolean[8];
    private double crossing(int side,int ms,double delay){
        double a=angle,x=0,y=0,best=0;
        int eligible=0;
        for(int i=0;i<count;i++){
            Car c=cars.get(i);
            vx[i]=c.vx;vy[i]=c.vy;
            px[i]=c.x+delay*(c.vx-speed()*cos(a));
            py[i]=c.y+delay*(c.vy-speed()*sin(a));
            tracked[i]=c.seen>=3 && c.dist>=26 &&
                c.x*cos(a)+c.y*sin(a)<12 && c.x*c.vx+c.y*c.vy < -25*c.dist;
            if(tracked[i])eligible++;
        }
        if(eligible<2)return 0;
        final double dt=.05;
        for(int k=1;k<=16;k++){
            double turn=min(dt,max(0,ms*.001-(k-1)*dt));
            double da=turn*side*rate;
            double nextX=x+92*turn*cos(a+.5*da)+108*(dt-turn)*cos(a+da);
            double nextY=y+92*turn*sin(a+.5*da)+108*(dt-turn)*sin(a+da);
            a+=da;
            for(int i=0;i<count;i++){
                if(k>2){
                    double dx=x-px[i],dy=y-py[i];
                    double scale=119/max(1,sqrt(dx*dx+dy*dy));
                    double ax=dx*scale-vx[i],ay=dy*scale-vy[i];
                    double gain=min(.38,15/max(1,sqrt(ax*ax+ay*ay)));
                    vx[i]+=ax*gain;vy[i]+=ay*gain;
                }
                px[i]+=vx[i]*dt;py[i]+=vy[i]*dt;
                double dx=nextX-px[i],dy=nextY-py[i];
                if(dx*dx+dy*dy<24*24)return 0;
                if(!tracked[i]||k<3)continue;
                for(int j=0;j<i;j++){
                    if(!tracked[j])continue;
                    double u=px[i]-px[j],v=py[i]-py[j],gap=u*u+v*v;
                    if(gap>16*16)continue;
                    Car c=cars.get(i),d=cars.get(j);
                    double du=c.x-d.x,dv=c.y-d.y;
                    if(du*du+dv*dv<21*21)continue;
                    best=max(best,22-sqrt(gap)-.35*k);
                }
            }
            x=nextX;y=nextY;
        }
        return best;
    }
    // Prefer a natural crossing over an unnecessary swerve. Only lure
    // when the short turn improves convergence and both models allow it.
    private boolean lure(long now,double latency,double straight){
        if(count<2 || boosted || frontal || now<lureAfter || now-lastTurn<320 || latency>.10)return false;
        int ready=0;
        for(Car c:cars)if(c.seen>=3)ready++;
        if(ready<2)return false;
        double natural=crossing(0,0,latency);
        if(natural>=6 && straight<12)return true;
        double best=max(4,natural+2);
        for(int side:SIDES){
            int budget=remaining(now,side);
            for(int ms=64;ms<=144 && ms<=budget;ms+=40){
                double cost=risk(side,ms*.001,latency);
                if(cost>min(14,straight+4))continue;
                double score=crossing(side,ms,latency)-ms*.009-cost*.2;
                if(score>best){
                    best=score;direction=side;duration=ms;
                }
            }
        }
        bait=direction!=0;
        return bait;
    }
    private void plan(long now,int held,double latency){
        double ca=cos(angle),sa=sin(angle);
        boolean closing=false,lateral=false,clear=true;
        double closest=2,bearing=0,behind=999;
        for(Car c:cars){
            double ahead=c.x*ca+c.y*sa, across=c.y*ca-c.x*sa;
            double along=speed()-c.vx*ca-c.vy*sa, drift=c.vy*ca-c.vx*sa;
            double t=ahead/max(35,along);
            double off=across+drift*max(0,min(.48,t));
            if(ahead>0 && (abs(across)<62 || c.dist<82))clear=false;
            // Keep a forward corridor even for a newly visible police car.
            // Also cover cars crossing it from either edge.
            if(ahead>3 && ((along>24 && t<.62 && abs(off)<24) ||
                    (ahead<76 && abs(across)<20 && along>0))){
                frontal=true;
                if(t<closest){closest=t;bearing=.6*off+.4*across;}
            }
            if(ahead>=-9 && c.dist<36 && abs(across)<32)lateral=true;
            if(ahead < -10 && ahead > -64 && c.seen>=2 && abs(across)<min(24,-ahead*.62)){
                boolean aligned=now-lastTurn<1100 && lastTurn>0 && abs(across)<10;
                if(along< -1 || (ahead>-46 && along<12) || (aligned && along<7)){
                    closing=true;
                    behind=min(behind,-ahead);
                }
            }
        }
        pursuit=closing?min(5,pursuit+1):0;
        if(held!=0 || count==0)return;
        if(!frontal && !lateral && now<straightUntil)return;
        // Repeated short corrections must not indefinitely postpone a safe drift.
        boolean urgent=closing && behind<49 && now-lastTurn<1100 && lastTurn>0 && streak>=2;
        boolean boost=!boosted && closing && pursuit>=3 && clear && !frontal && !lateral && now>=boostAfter &&
            now-lastTurn>=(urgent?230:480);
        boolean tail=pursuit>=2 && now-lastTurn>=(urgent?360:650);
        boolean pair=count>=2 && !lateral && !frontal && !boosted && now>=lureAfter;
        if(!frontal && !lateral && !boost && !tail && !pair)return;
        double straight=risk(0,0,latency);
        if(pair && lure(now,latency,straight))return;
        if(!frontal && !lateral && !boost && !tail)return;
        double best=straight;
        // A drift must have a clear exit. No timer-induced turns on open road.
        if(boost){
            for(int side:SIDES){
                if(remaining(now,side)<380)continue;
                double score=risk(side,.38,latency);
                if(side==preferred && streak>=2)score+=4;
                if(score<110 && score<best+(urgent?20:6)){
                    best=score-(urgent?20:6);direction=side;duration=380;nitro=true;
                }
            }
            if(nitro)return;
        }

        if(!frontal && straight<2)return;
        int target=0;
        for(int side:SIDES){
            int limit=boosted?remaining(now,side):600;
            if(limit<40)continue;
            for(int ms=40;ms<=min(600,limit);ms+=20){
                double score=risk(side,ms*.001,latency);
                if(frontal && side*bearing>2)score+=min(8,abs(bearing)*.4);
                if(side!=preferred && now-lastTurn<280)score+=.9;
                if(!frontal && side==preferred && streak>=2 && now-lastTurn<950)score+=5;
                if(score+.2<best){best=score;direction=side;target=ms;}
            }
        }
        // Never send the whole estimated arc blindly. Reacquire the road
        // after each short stroke, even when the path spans a half-turn.
        if(target!=0){
            int budget=remaining(now,direction);
            if(budget<40)direction=0;
            else duration=min(budget,min(frontal?158:112,target));
        }
    }
    // state: 0 waiting for controls, 1 waiting for car, 2 stationary,
    // 3 live, 4 manual input. Never reuse the previous steering decision.
    public void update(int[] frame,int h,long now,int held,int age){
        state=direction=duration=count=0;
        moving=nitro=frontal=bait=false;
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
        // A game may render the last pressed arrow for a few frames after
        // Android reports UP. Track it visually, without sending a touch.
        if(held!=0){
            lastHeld=held;releaseBy=now+135;
        }
        boolean settling=mode==2 && held==0 && litSide==lastHeld &&
            now<=releaseBy && good>0;
        if(mode==2 && held==0 && !settling){
            state=4;good=pursuit=0;prior.clear();return;
        }
        state=1;
        double dt=(now-observed)*.001,old=angle;
        if(!player(good>0?dt:0,settling?litSide:held)){pursuit=good=0;prior.clear();return;}
        if(held!=0 && dt>.02 && dt<.14){
            double measured=held*atan2(sin(angle-old),cos(angle-old))/dt;
            if(measured>3.4 && measured<6.0)rate=.93*rate+.07*measured;
        }
        int sig=detect(good>0?dt:0,old);
        state=2;
        if(good++==0){lastSignature=sig;observed=changed=now;return;}
        if(sig==lastSignature){if(now-changed>190){good=pursuit=0;prior.clear();}return;}
        lastSignature=sig;observed=changed=now;moving=true;state=3;
        if(settling){state=2;return;}
        plan(now,held,min(.125,max(.02,age*.001+.025)));
    }
}

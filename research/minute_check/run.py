"""Side check (owner 2026-12-26 «نعم»): the record's trades and random hours of the same days, replayed on ONE-MINUTE bars.
Read-only: the frozen record is not touched. Prints totals only — no prices. Written before its result was seen.
TRAIL  = the record's rule (target .65 % / 15 $, trail .4 % / 8 $ never under the target, -5 %, 48 open hours) minute by minute.
PLAIN  = the same, sold exactly at the target.
LATE   = TRAIL, entered at the market 5 minutes after the app said it (not for «buy at X» orders)."""
import json,os,sys,time,urllib.request,collections,random
from datetime import datetime,timedelta,timezone
from bisect import bisect_left
L=sys.argv[1]+'/studies/'
FEE={"XAU":.0005,"BTC":.0016,"ETH":.0016,"SOL":.0022,"XRP":.0022,"BNB":.0016,"DOGE":.0022}
T=lambda s:datetime.fromisoformat(s.replace('Z','+00:00')).replace(tzinfo=timezone.utc).timestamp()
S0=T('2026-12-09T20:00:00Z'); NOW=time.time()//60*60
def get(u):
    for k in range(5):
        try:
            with urllib.request.urlopen(urllib.request.Request(u,headers={'User-Agent':'aq'}),timeout=30) as r: return json.loads(r.read())
        except Exception as e:
            err=type(e).__name__; time.sleep(5*(k+1))
    raise SystemExit('fetch failed '+err)
def minutes(a):
    out={}
    if a!='XAU':
        t=int(S0*1000)
        while t<NOW*1000:
            r=get(f'https://data-api.binance.vision/api/v3/klines?symbol={a}USDT&interval=1m&startTime={t}&limit=1000')
            if not r: break
            for k in r: out[k[0]//1000]=tuple(map(float,k[1:5]))
            t=r[-1][0]+60000
    else:
        end=NOW
        while end>S0:
            f=lambda x:datetime.fromtimestamp(x,timezone.utc).strftime('%Y-%m-%d%%20%H:%M:%S')
            p=get(f'https://api.twelvedata.com/time_series?symbol=XAU/USD&interval=1min&outputsize=5000&timezone=UTC&start_date={f(S0)}&end_date={f(end)}&apikey='+os.environ['TWELVEDATA_API_KEY'].strip())
            v=p.get('values') or []
            if not v: print('gold stop:',p.get('code')); break
            for x in v: out[T(x['datetime'].replace(' ','T'))]=tuple(float(x[k]) for k in('open','high','low','close'))
            e=min(T(x['datetime'].replace(' ','T')) for x in v)-60
            if e>=end or len(v)<5000: break
            end=e; time.sleep(9)
    if a=='XAU':                                       # closed market out: Fri 22:00 - Sun 23:00 UTC, 25 Dec, the daily hour 22, flat hours
        def shut(k):
            d=datetime.fromtimestamp(k,timezone.utc); w=d.weekday()
            return w==5 or (w==4 and d.hour>=22) or (w==6 and d.hour<23) or d.hour==22 or (d.month,d.day)==(12,25)
        rng=collections.defaultdict(set)
        for k,b in out.items(): rng[k//3600].update((b[1],b[2]))
        out={k:b for k,b in out.items() if not shut(k) and len(rng[k//3600])>4}
    ks=sorted(k for k in out if k<NOW-60); return ks,[out[k] for k in ks]
def pct(a,sd,e,x):
    f=FEE[a]; b,s=(e,x) if sd>0 else (x,e)
    return (s*(1-f/2)/(b*(1+f/2))-1)*100
def replay(a,sd,e,ks,bs,i,mode):
    """from minute index i; None when it is not finished yet"""
    tg=15/e if a=='XAU' else .0065; tl=8 if a=='XAU' else None; pk=None; hrs=set(); m=lambda p:p if sd>0 else 2*e-p
    tp=e*(1+tg); lvl=lambda p:max(p-tl if tl else p*.996,tp)
    for j in range(i,len(ks)):
        o,h,l,c=bs[j]
        if sd<0: o,h,l,c=m(o),m(l),m(h),m(c)
        hrs.add(ks[j]//3600)
        if pk is not None:
            if l<=lvl(pk): return pct(a,sd,e,m(min(lvl(pk),o)))
            pk=max(pk,h)
        else:
            if l<=e*.95: return pct(a,sd,e,m(min(e*.95,o)))
            if h>=tp:
                if mode=='PLAIN': return pct(a,sd,e,m(tp))
                pk=h
                if c<=lvl(pk): return pct(a,sd,e,m(tp))          # inside one minute: the lower of the two readings
            elif len(hrs)>48: return pct(a,sd,e,m(o))
    return None
def main():
    tr=[]
    for f,sd in(('our_trades_05.jsonl',1),('our_sells_06.jsonl',-1)):
        op,cl={},{}
        for x in open(L+f):
            r=json.loads(x);d=r['data']
            if r['kind']=='OPEN':op[d['id']]=d
            elif 'pnl_pct' in d:cl[d['id']]=d['pnl_pct']
        tr+=[(sd,d['asset'],d,cl.get(i)) for i,d in op.items()]
    R=collections.defaultdict(list); RND=collections.defaultdict(list); gap=collections.defaultdict(list); miss=collections.Counter()
    for a in FEE:
        ks,bs=minutes(a); print(a,'minutes',len(ks),flush=True)
        if not ks: continue
        for sd,b,d,rec in tr:
            if b!=a: continue
            t=T(d['opened']);e=float(d['entry']); now=str(d.get('kind') or '').endswith('_NOW'); i=bisect_left(ks,t)
            if i>=len(ks) or ks[i]-t>4*3600: miss[a,'nobar']+=1; continue
            if not now:                                            # an order at X: the first minute of the hour that reaches it
                q=[j for j in range(i,min(i+60,len(ks))) if (bs[j][2]<=e if sd>0 else bs[j][1]>=e)]
                if not q: miss[a,'never reached X']+=1; continue
                i=q[0]+1
            else: gap[a].append(abs(bs[i][0]/e-1)*100)
            v={'TRAIL':replay(a,sd,e,ks,bs,i,'TRAIL'),'PLAIN':replay(a,sd,e,ks,bs,i,'PLAIN')}
            if now and i+5<len(ks): v['LATE']=replay(a,sd,bs[i+5][0],ks,bs,i+5,'TRAIL')
            if rec is None or v['TRAIL'] is None or v['PLAIN'] is None: miss[a,'still open']+=1; continue
            R[a,sd].append((t//86400,rec,v['TRAIL'],v['PLAIN'],v.get('LATE'),now))
        for sd in(1,-1):
            for i in range(0,len(ks)):
                if ks[i]%3600==0 and ks[i]>=T('2026-12-10T00:00:00Z' if sd>0 else '2026-12-11T16:00:00Z'):
                    x,y=replay(a,sd,bs[i][0],ks,bs,i,'TRAIL'),replay(a,sd,bs[i][0],ks,bs,i,'PLAIN')
                    if x is not None and y is not None: RND[a,sd].append((ks[i]//86400,x,y))
    mean=lambda z:sum(z)/len(z) if z else float('nan'); win=lambda z:100*sum(x>0 for x in z)/max(1,len(z))
    def boot(rows,col):
        by=collections.defaultdict(list)
        for x in rows: by[x[0]].append(x[col])
        D=list(by.values()); rg=random.Random(1); m=[]
        for _ in range(2000):
            z=[v for _ in D for v in rg.choice(D)]; m.append(mean(z))
        m.sort(); return f'[{m[50]:+.2f},{m[1949]:+.2f}]'
    print('SPLIT kind side group n avgTRAIL win day-CI avgPLAIN | same-day random avg (weighted by the same assets and days)')
    for sd in(1,-1):
        for nm,g in(('XAU',('XAU',)),('CRYPTO',tuple(a for a in FEE if a!='XAU'))):
            for kd in(True,False):
                r=[(a,)+x for a in g for x in R[a,sd] if x[5]==kd]
                if len(r)<3: continue
                rd=collections.defaultdict(list)
                for a in g:
                    for x in RND[a,sd]: rd[a,x[0]].append(x[1])
                pr=[(x[1],x[3]-mean(rd[x[0],x[1]])) for x in r if rd.get((x[0],x[1]))]
                print('NOW' if kd else 'ORDER','BUY' if sd>0 else 'SELL',nm,len(r),f'{mean([x[3] for x in r]):+.3f} {win([x[3] for x in r]):.0f}%',boot(r and [x[1:] for x in r],2),f'{mean([x[4] for x in r]):+.3f}','| minus random same asset+day',f'{mean([x[1] for x in pr]):+.3f}',boot(pr,1),len(pr))
    print('missing',dict(miss)); print('gap entry vs next minute %',{a:round(mean(g),3) for a,g in gap.items()})
    groups=[(a,(a,)) for a in FEE]+[('CRYPTO',tuple(a for a in FEE if a!='XAU')),]
    for sd in(1,-1):
        print('\nBUY' if sd>0 else '\nSELL-REBUY'); print('group n | recorded sum avg win | TRAIL sum avg win day-CI | PLAIN sum avg win | LATE n avg | RANDOM n TRAIL avg win | RANDOM PLAIN avg')
        for nm,g in groups:
            r=[x for a in g for x in R[a,sd]]; q=[x for a in g for x in RND[a,sd]]
            if not r: continue
            c=lambda k:[x[k] for x in r]; lt=[x[4] for x in r if x[4] is not None]
            print(nm,len(r),'|',f'{sum(c(1)):+.1f} {mean(c(1)):+.3f} {win(c(1)):.0f}%','|',f'{sum(c(2)):+.1f} {mean(c(2)):+.3f} {win(c(2)):.0f}% {boot(r,2)}','|',f'{sum(c(3)):+.1f} {mean(c(3)):+.3f} {win(c(3)):.0f}%','|',len(lt),f'{mean(lt):+.3f}','|',len(q),f'{mean([x[1] for x in q]):+.3f} {win([x[1] for x in q]):.0f}%','|',f'{mean([x[2] for x in q]):+.3f}')
main()

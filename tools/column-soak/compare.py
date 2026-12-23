"""How far soaks differ: compare.py <game folder> <game folder> ... Feed rows are matched where both runs stand at one
committed process time; two runs of the same code differ by the solver threads' timing, so run one twice for the spread."""
import csv,sys
def rows(d,f): return list(csv.reader(open(f'{d}/{f}',encoding='utf-8')))
def rel(x,y):
    try: x=float(x);y=float(y)
    except: return None
    if x!=x and y!=y or x==y: return 0.0
    if x!=x or y!=y: return 9.0
    return abs(x-y)/max(abs(x),abs(y))
def cmp(p,q):
    print('==',p,'against',q)
    b,a=rows(p,'soak-feed.csv'),rows(q,'soak-feed.csv'); same=other=moved=0; w=0
    for x,y in zip(b[1:],a[1:]):
        if x[2]!=y[2]: other+=1; continue
        same+=1; r=max((rel(x[j],y[j]) or 0) for j in range(7,11)); w=max(w,r); moved+=r>0
    print('  feed rows at one committed time',same,'of',same+other,'that differ',moved,'largest',w)
    b,a=rows(p,'soak-devices.csv'),rows(q,'soak-devices.csv'); h=b[0]
    for t in (1000,3000,6000):
        v=[(rel(x[j],y[j]),x[1],x[2],h[j],x[j],y[j]) for x,y in zip(b[1:],a[1:]) if int(x[0])==t for j in (6,7,8,10)]
        v=[z for z in v if z[0]]; v.sort(key=lambda z:-z[0]); print('  devices at',t,'p, T, mass, level that differ',len(v),v[:1])
    for d in (p,q):
        r=rows(d,'soak-islands.csv')[1:]; print('  ',d,'accepted',sum(int(x[7]) for x in r),'rejected',sum(int(x[8]) for x in r))
for i in range(1,len(sys.argv)-1): 
    for j in range(i+1,len(sys.argv)): cmp(sys.argv[i],sys.argv[j])

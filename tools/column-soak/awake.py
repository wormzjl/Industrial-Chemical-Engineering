"""awake.py <soak dir>...: share at rest per 12,000 ticks and why each network is awake in the last 12,000 ticks."""
import csv,collections,re,sys
for p in sys.argv[1:]:
    r=list(csv.reader(open(p+'/soak-islands.csv',encoding='utf-8')))[1:]; q=collections.defaultdict(lambda:collections.defaultdict(list))
    for x in r: q[int(x[1])][(int(x[0])-1)//12000].append(x)
    n=max(max(v) for v in q.values()); print('==',p)
    for k,v in sorted(q.items()):
        c=collections.Counter(re.sub(r'(by|of) [\d.E-]+',r'\1 #',y[11])[:80] for y in v[n] if not y[2].startswith('STEADY'))
        print(k,*['%d%%'%(100*sum(y[2].startswith(('STEADY','REVALID')) for y in v[i])//max(1,len(v[i]))) for i in range(n+1)],c.most_common(3))

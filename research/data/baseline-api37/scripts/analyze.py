import csv,collections,statistics as st,math,sys
def load(n): return list(csv.DictReader(open(n+'.csv')))
def uniq(r,k,m=6):
    c=collections.Counter(x[k] for x in r); return dict(c.most_common(m)) if len(c)<=m else f'{len(c)} distinct, e.g. {list(c)[:4]}'
META='toolType deviceId source flags pressure size touchMajor touchMinor toolMajor orientation classification buttonState xPrecision yPrecision history pointerCount pointerId x y verified vDeviceId vObscured vFlag800'.split()
for n in ['app_max','app_g120','app_g60','app_i100','app_verify','ctl_overlay','ctl_noservice','ctl_underoverlay']:
    r=load(n); print('\n##',n,len(r),dict(collections.Counter(x['action'] for x in r)))
    if n in('app_max','app_verify','ctl_overlay','ctl_noservice','ctl_underoverlay'):
        for k in META: print('  ',k,uniq(r,k))
    else: print('   distinct (x,y):',len({(x['x'],x['y']) for x in r}),' meta', {k:uniq(r,k) for k in ('toolType','deviceId','flags','pressure')})
def stats(v): 
    v=sorted(v); m=st.mean(v); return f'n={len(v)} mean={m:.3f} sd={st.pstdev(v):.3f} cv={st.pstdev(v)/m:.4f} min={v[0]:.3f} p5={v[len(v)//20]:.3f} med={st.median(v):.3f} p95={v[len(v)*95//100]:.3f} max={v[-1]:.3f}'
print('\n#### timing')
for n in ['app_max','app_g120','app_g60','app_i100','ctl_overlay']:
    r=load(n); D=[x for x in r if x['action']=='ACTION_DOWN']; U=[x for x in r if x['action']=='ACTION_UP']
    ev=[int(x['eventNs']) for x in D]; de=[int(x['deliveredNs']) for x in D]
    allE=[int(x['eventNs']) for x in r]
    print('\n',n,'ms-aligned event timestamps:',sum(e%1000000==0 for e in allE),'/',len(allE))
    iv=[(b-a)/1e6 for a,b in zip(ev,ev[1:])]; dv=[(b-a)/1e6 for a,b in zip(de,de[1:])]
    print('  event intervals   ',stats(iv)); print('  delivered interval',stats(dv))
    print('  event interval histogram',collections.Counter(round(i,3) for i in iv).most_common(8))
    pr=[(int(u['eventNs'])-int(d['eventNs']))/1e6 for d,u in zip(D,U)]
    print('  press (event)     ',stats(pr),collections.Counter(round(p,3) for p in pr).most_common(4))
    pd=[(int(u['deliveredNs'])-int(d['deliveredNs']))/1e6 for d,u in zip(D,U)]; print('  press (delivered) ',stats(pd))
    print('  lag               ',stats([(b-a)/1e6 for a,b in zip(ev,de)]))
    if n!='ctl_overlay':
        mode=collections.Counter(round(i) for i in iv).most_common(1)[0][0]
        run=1; runs=[]; gaps=[]
        for i in iv:
            if round(i)==mode: run+=1
            else: runs.append(run); gaps.append(round(i)); run=1
        print('  runs between off-grid gaps',runs[:14],'... gaps',collections.Counter(gaps).most_common(8))

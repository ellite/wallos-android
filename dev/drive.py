"""Drives the app in dev/emulator.sh by what is on screen.

    PYTHONPATH=dev python3 -c "from drive import *; tap('Settings', -1); print(texts()); shot('settings')"

Screenshots go to $SHOTS, build/shots by default.
"""
import os,subprocess,re,time
import xml.etree.ElementTree as ET
BASE=['docker','exec','wallos-emulator','adb']
SHOTS=os.environ.get('SHOTS','build/shots')+'/'
def adb(*a,binary=False):
    r=subprocess.run(BASE+list(a),capture_output=True,timeout=90)
    return r.stdout if binary else r.stdout.decode(errors='replace')
def nodes():
    for _ in range(5):
        adb('shell','uiautomator','dump','/sdcard/u.xml')
        x=adb('exec-out','cat','/sdcard/u.xml')
        if x.startswith('<?xml'): break
        time.sleep(1)
    out=[]
    for n in ET.fromstring(x[x.index('<hierarchy'):]).iter('node'):
        b=list(map(int,re.findall(r'\d+',n.get('bounds'))))
        out.append((n.get('text') or n.get('content-desc') or '',(b[0]+b[2])//2,(b[1]+b[3])//2))
    return out
def texts(): return [t for t,_,_ in nodes() if t]
def tap(label,nth=0,exact=True,wait=1.2):
    for _ in range(8):
        hits=[(x,y) for t,x,y in nodes() if (t==label if exact else label in t)]
        if len(hits)>(nth if nth>=0 else 0):
            x,y=hits[nth]; adb('shell','input','tap',str(x),str(y)); time.sleep(wait); return
        time.sleep(1)
    raise SystemExit(f'not found: {label!r}; on screen: {texts()}')
def type_(s): adb('shell','input','text',s.replace(' ','%s')); time.sleep(0.6)
def back(): adb('shell','input','keyevent','4'); time.sleep(1)
def swipe(): adb('shell','input','swipe','540','1800','540','600','300'); time.sleep(1)
def shot(name):
    os.makedirs(SHOTS,exist_ok=True)
    open(SHOTS+name+'.png','wb').write(adb('exec-out','screencap','-p',binary=True))

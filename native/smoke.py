import subprocess as sp, time, re, xml.etree.ElementTree as ET

def adb(*args):
    return sp.check_output(['adb',*args])

def shell(*args):
    return adb('shell',*args).decode().strip()

def snap(name):
    open(name+'.png','wb').write(adb('exec-out','screencap','-p'))

def find(label,tap=True):
    for _ in range(5):
        time.sleep(.6)
        shell('uiautomator','dump','/sdcard/ui.xml')
        xml=shell('cat','/sdcard/ui.xml')
        if not xml.startswith('<?xml'): continue
        nodes=list(ET.fromstring(xml).iter('node'))
        for n in nodes:
            if label.lower() in [n.get(k,'').lower() for k in ['text','content-desc','class']]:
                if tap:
                    x,y,a,b=map(int,re.findall(r'\d+',n.get('bounds')))
                    shell('input','tap',str((x+a)//2),str((y+b)//2))
                print('Found',label,flush=True)
                return nodes
    print([(n.get('text'),n.get('bounds')) for n in nodes],shell('logcat','-d','-b','crash')[-2000:])
    snap('failure')
    raise AssertionError(label)

shell('svc','wifi','disable')
shell('svc','data','disable')
shell('cmd','connectivity','airplane-mode','enable')
assert shell('settings','get','global','airplane_mode_on')=='1'
print(adb('install','sample.apk'))
def launch():
    shell('am','start','-W','-n','com.birdscope.app/.LauncherActivity')

launch()
find('Field guide',False)
snap('guide')
find('android.widget.EditText')
shell('input','text','alcedo%satthis')
time.sleep(1)
shell('input','keyevent','KEYCODE_BACK')
find('Save Common Kingfisher')
find('Saved')
find('Common Kingfisher')
find('Log sighting',False)
snap('species')
find('Log sighting')
find('android.widget.EditText')
shell('input','text','Hyderabad')
time.sleep(.8)
if 'mInputShown=true' in shell('dumpsys','input_method'):
    shell('input','keyevent','KEYCODE_BACK')
find('Save sighting')
find('Field journal',False)
shell('am','force-stop','com.birdscope.app')
launch()
find('Saved')
find('Common Kingfisher',False)
find('Journal')
find('Common Kingfisher',False)
snap('journal')
find('Nearby')
find('Search',False)
snap('nearby')

def check_row(name, labels, separation):
    nodes=find(labels[0],False)
    bounds={n.get('text'):list(map(int,re.findall(r'\d+',n.get('bounds')))) for n in nodes}
    cells=[bounds[label] for label in labels]
    print(name, cells,flush=True)
    x,y,r,b=cells[0]
    assert b-y>=48
    for i,(left,top,right,bottom) in enumerate(cells):
        assert (top,bottom)==(y,b) and abs((right-left)-(r-x))<=1
        if i: assert left-cells[i-1][2]==separation
    snap(name)

def layout(size):
    check_row(size+'-nav',['Guide','Nearby','Saved','Journal'],0)
    check_row(size+'-nearby',['25 km','Locate'],12)
    find('Journal')
    check_row(size+'-journal',['Import CSV','Export CSV'],12)
    find('Guide')
    find('Field guide',False)
    snap(size+'-guide')

layout('compact')
shell('am','force-stop','com.birdscope.app')
shell('wm','density','160')
shell('wm','size','396x880')
time.sleep(1)
launch()
find('Nearby')
layout('tall')

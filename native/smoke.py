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
            if label in (n.get('text'),n.get('content-desc'),n.get('class')):
                if tap:
                    x,y,a,b=map(int,re.findall(r'\d+',n.get('bounds')))
                    shell('input','tap',str((x+a)//2),str((y+b)//2))
                print('Found',label,flush=True)
                return
    print(xml[:2500],shell('logcat','-d','-b','crash')[-2000:])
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
shell('input','text','Hyderabad')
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

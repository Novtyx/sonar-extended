#!/usr/bin/env python3
"""Build a reproducible modified Sonar release with javac against real Velocity.
The upstream jar is a pinned official binary built from the full supplied source tree.
Only changed Java classes are recompiled; untouched classes remain byte-for-byte identical.
"""
import json, os, pathlib, shutil, struct, subprocess, sys, zipfile
ROOT=pathlib.Path(__file__).resolve().parents[1]
DEPS=ROOT/'.build-deps'
CLASSES=DEPS/'classes'
SRC=DEPS/'overlay-src'
JDK=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else pathlib.Path(shutil.which('javac') or 'javac').resolve().parent
RELOCS={
 'caffeine':{'com/github/benmanes/caffeine':'xyz/jonesdev/sonar/libs/caffeine'},
 'gson':{'com/google/gson':'xyz/jonesdev/sonar/libs/gson'},
 'ormlite':{'com/j256/ormlite':'xyz/jonesdev/sonar/libs/ormlite'},
 'filters':{'com/jhlabs':'xyz/jonesdev/sonar/libs/jhlabs'},
 'simpleyaml':{'org/yaml/snakeyaml':'xyz/jonesdev/sonar/libs/snakeyaml'},
}
def rename(v,m):
    for src,dst in m.items():
        v=v.replace(src,dst).replace(src.replace('/','.'),dst.replace('/','.'))
    return v
def relocate(data,m):
    if data[:4] != b'\xca\xfe\xba\xbe': return data
    count=struct.unpack_from('>H',data,8)[0]; i=1; off=10; out=bytearray(data[:10])
    sizes={3:4,4:4,5:8,6:8,7:2,8:2,9:4,10:4,11:4,12:4,15:3,16:2,17:4,18:4,19:2,20:2}
    while i<count:
        t=data[off]; off+=1; out.append(t)
        if t==1:
            n=struct.unpack_from('>H',data,off)[0]; off+=2
            val=data[off:off+n]
            for src,dst in m.items():
                val=val.replace(src.encode(),dst.encode()).replace(src.replace('/','.').encode(),dst.replace('/','.').encode())
            off+=n;out.extend(struct.pack('>H',len(val)));out.extend(val)
        else:
            n=sizes[t];out.extend(data[off:off+n]);off+=n
            if t in (5,6): i+=1
        i+=1
    return bytes(out)+data[off:]
def library(name,m):
    result={}
    with zipfile.ZipFile(DEPS/(name+'.jar')) as z:
        for path in z.namelist():
            if path.endswith('/') or path.endswith('module-info.class') or path.startswith('META-INF/versions/'): continue
            data=z.read(path)
            if path.startswith('META-INF/'):
                if 'LICENSE' in path.upper() or 'NOTICE' in path.upper():
                    result['META-INF/sonar-extended-licenses/'+name+'/'+path.split('/')[-1]]=data
                elif path.startswith('META-INF/services/'):
                    result[rename(path,m)]=rename(data.decode(),m).encode()
                continue
            result[rename(path,m)]=relocate(data,m) if path.endswith('.class') else data
    return result
libs={}
for name,m in RELOCS.items(): libs.update(library(name,m))
with zipfile.ZipFile(DEPS/'embedded-compile.jar','w',zipfile.ZIP_DEFLATED) as z:
    for k,v in sorted(libs.items()): z.writestr(k,v)
for d in [CLASSES,SRC]:
    if d.exists(): shutil.rmtree(d)
    d.mkdir(parents=True)
files=[
 'velocity/src/main/java/xyz/jonesdev/sonar/velocity/SonarVelocityPlugin.java',
 'velocity/src/main/java/xyz/jonesdev/sonar/velocity/antibot/VelocityInboundHandler.java',
 'velocity/src/main/java/xyz/jonesdev/sonar/velocity/extended/ExtendedSettings.java',
 'velocity/src/main/java/xyz/jonesdev/sonar/velocity/extended/ExtendedRuntime.java',
 'common/src/main/java/xyz/jonesdev/sonar/common/boot/LibraryLoader.java',
 'common/src/main/java/xyz/jonesdev/sonar/common/verification/TransferTarget.java',
 'common/src/main/java/xyz/jonesdev/sonar/common/verification/VerificationHandler.java',
 'common/src/main/java/xyz/jonesdev/sonar/common/util/ProtocolUtil.java',
 'common/src/main/java/xyz/jonesdev/sonar/common/util/ComponentHolder.java',
]
for file in files:
    p=SRC/file;p.parent.mkdir(parents=True,exist_ok=True)
    s=(ROOT/file).read_text().replace('import org.bstats.', 'import xyz.jonesdev.sonar.libs.bstats.').replace('import com.alessiodp.libby.', 'import xyz.jonesdev.sonar.libs.libby.').replace('import com.google.gson.', 'import xyz.jonesdev.sonar.libs.gson.')
    p.write_text(s)
cp=os.pathsep.join(str(DEPS/x) for x in ['Sonar-upstream.jar','velocity.jar','annotations.jar','lombok.jar','embedded-compile.jar'])
subprocess.run([str(JDK/('javac.exe' if os.name=='nt' else 'javac')),'--release','17','-cp',cp,'-processorpath',str(DEPS/'lombok.jar'),'-d',str(CLASSES),*map(str,SRC.rglob('*.java'))],check=True)
overlays={str(p.relative_to(CLASSES)):p.read_bytes() for p in CLASSES.rglob('*.class')}
for p in (ROOT/'common/src/main/resources/assets/config').glob('*.yml'): overlays['assets/config/'+p.name]=p.read_bytes()
overlays.update(libs)
for p in (ROOT/'packaging/licenses').glob('*'): overlays['META-INF/sonar-extended-licenses/'+p.name]=p.read_bytes()
overlays['sonar-extended-embedded-libraries.txt']=b'Simple-YAML 1.8.4; Gson 2.11.0; Caffeine 3.2.3; ORMLite 6.1; JHLabs 2.0.235-1\n'
with zipfile.ZipFile(DEPS/'Sonar-upstream.jar') as zin:
    meta=json.loads(zin.read('velocity-plugin.json'))
    meta.update(name='Sonar Extended',version='2.1.55-extended.2',description='Sonar anti-bot fork with configurable trusted nicknames and Velocity backend routing.')
    meta['authors'].append('Sonar Extended contributors')
    overlays['velocity-plugin.json']=json.dumps(meta,indent=2).encode()
    overlays['META-INF/MANIFEST.MF']=zin.read('META-INF/MANIFEST.MF').replace(b'Implementation-Version: 2.1.55',b'Implementation-Version: 2.1.55-extended.2')
    overlays['LICENSE']=(ROOT/'LICENSE').read_bytes()
    out=ROOT/'dist/Sonar-Extended-Velocity.jar';out.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            if info.filename not in overlays: zout.writestr(info,zin.read(info.filename))
        for k,v in sorted(overlays.items()): zout.writestr(k,v)
print(out, out.stat().st_size)

import zipfile,subprocess
from pathlib import Path
w=Path.cwd()
out=Path('../../outputs/知形制衣_团队初版09')
out.mkdir(exist_ok=True)
vendor=w.parent/'agent_intake_20261205/vendor'
page=w/'fit.html'
page.write_text(Path('live.html').read_text('utf8')+'<script>'+Path('live-bundle.js').read_text('utf8')+'</script>',encoding='utf8')
classes=w/'Android/app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes'
cache=w.parent/'android_build/gradle-user-home/caches/modules-2/files-2.1'
libs=[next((cache/'org.jetbrains.kotlin/kotlin-stdlib').rglob('kotlin-stdlib-2.4.21.jar')),next((cache/'org.jetbrains.kotlinx/kotlinx-serialization-core-jvm').rglob('*.jar'))]
java=Path('C:/Program Files/Java/jdk-21/bin')
subprocess.run([java/'javac.exe','-encoding','UTF-8','-cp',';'.join(map(str,[classes]+libs)),str(w/'Studio.java')],check=True)
with zipfile.ZipFile(out/'Studio.jar','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nMain-Class: Studio\n\n')
 for p in [w/'Studio.class',w/'sport.glb',page,*list((w/'Android/app/src/main/assets').glob('*'))]:z.write(p,p.name)
 for d in ['render3d','domain','engine']:
  for p in (classes/'com/eth3rain/customtailoring'/d).glob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 for lib in libs:
  with zipfile.ZipFile(lib) as l:
   for n in l.namelist():
    if n.endswith('.class') and n.startswith('kotlin'):z.writestr(n,l.read(n))
 z.write(vendor/'LICENSE.txt','three-license.txt')
(out/'启动试穿.cmd').write_bytes(b'@echo off\r\ncd /d "%~dp0"\r\nset "J=C:\\Program Files\\Java\\jdk-21\\bin\\java.exe"\r\nif not exist "%J%" set "J=java"\r\n"%J%" -jar Studio.jar\r\nif errorlevel 1 pause\r\n')
print(out)

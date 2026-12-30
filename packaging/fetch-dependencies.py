#!/usr/bin/env python3
"""Download exact upstream build inputs and verify SHA256s."""
import pathlib, hashlib, subprocess
root=pathlib.Path(__file__).resolve().parents[1]
deps=root/'.build-deps';deps.mkdir(exist_ok=True)
maven='https://repo.maven.apache.org/maven2/'
files={
 'Sonar-upstream.jar':('https://github.com/jonesdevelopment/sonar/releases/download/2.1.55/Sonar-Velocity.jar','65b6e082d3fbd0af894ca7883be0d2da3ca9e4e06d3ec90d768a2f30f99693ec'),
 'velocity.jar':('https://fill-data.papermc.io/v1/objects/b4e3164df5377346854dc6cb9e6a78022b1946ff69e89676313f5f6f1c6f0fb3/velocity-3.5.1-615.jar','b4e3164df5377346854dc6cb9e6a78022b1946ff69e89676313f5f6f1c6f0fb3'),
 'lombok.jar':(maven+'org/projectlombok/lombok/1.18.48/lombok-1.18.48.jar','85477a4655ebb2c074a9099cfb749be454449fee564d4282610df1b85f7c508b'),
 'annotations.jar':(maven+'org/jetbrains/annotations/26.1.0/annotations-26.1.0.jar','ebc7aec252ed0c7d2d04c039d7f00e69f7b86b1f493c741d67b3ef31b986b054'),
 'simpleyaml.jar':('https://jitpack.io/com/github/Carleslc/Simple-YAML/Simple-Yaml/1.8.4/Simple-Yaml-1.8.4.jar','215e3eb57a82b3cbe5e9117f96943b5beec0f07364c5e5957ad4222391b17a4a'),
 'caffeine.jar':(maven+'com/github/ben-manes/caffeine/caffeine/3.2.3/caffeine-3.2.3.jar','ca70c90a5d1ce1511880ce9c93d4ad22108f61111d3daf91eb52762b571bd179'),
 'gson.jar':(maven+'com/google/code/gson/gson/2.11.0/gson-2.11.0.jar','57928d6e5a6edeb2abd3770a8f95ba44dce45f3b23b7a9dc2b309c581552a78b'),
 'ormlite.jar':(maven+'com/j256/ormlite/ormlite-jdbc/6.1/ormlite-jdbc-6.1.jar','0e960770a244d10d639702bd7e540ed335ca1764b0bf98a26557efa0fbd8527f'),
 'filters.jar':(maven+'com/jhlabs/filters/2.0.235-1/filters-2.0.235-1.jar','a37202f03eae99ab1faf2a89eeaee3665c8489f45b1aeb0d5926d78a54c613bf'),
}
for name,(url,sha) in files.items():
 path=deps/name
 if not path.exists():
  subprocess.run(['curl','-fL','--retry','2','-o',str(path),url],check=True)
 if hashlib.sha256(path.read_bytes()).hexdigest()!=sha:
  raise SystemExit('SHA256 mismatch: '+name)
 print('OK',name)

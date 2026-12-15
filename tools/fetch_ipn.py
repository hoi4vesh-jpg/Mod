"""Resolve the exact upstream file, never silently upgrade the inventory hooks."""
import hashlib, json, pathlib, sys, urllib.request, time
digest='4e9c432d5b8efd2988c8a00e5e25c7bae985320037ecd95c74fa0102e3590fbf'
def fetch(url):
    for attempt in range(3):
        try:
            request=urllib.request.Request(url,headers={'User-Agent':'hoi4vesh-jpg/Mod (Craft Assistant CI)'})
            with urllib.request.urlopen(request,timeout=30) as r:
                return r.read()
        except OSError:
            if attempt==2: raise
            time.sleep(3)
path=pathlib.Path(sys.argv[1])
if not path.exists():
    version=json.loads(fetch('https://api.modrinth.com/v2/version_file/91a031e86f08ca7a018c6c65c1e57aac39d5bf8a14d299d2ed8aab86f8deddbeecd54496fb4d8f3e2e00a30b8058ab9fe70910b448507829005733528c667685?algorithm=sha512'))
    data=fetch(next(f['url'] for f in version['files'] if f['filename']=='InventoryProfilesNext-fabric-1.20-1.10.20.jar'))
    if hashlib.sha256(data).hexdigest()!=digest: raise ValueError('IPN checksum mismatch')
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(data)
if hashlib.sha256(path.read_bytes()).hexdigest()!=digest: raise ValueError('IPN checksum mismatch')
if '--smoke' in sys.argv:
    for project in ['libipn','fabric-language-kotlin']:
        versions=json.loads(fetch('https://api.modrinth.com/v2/project/'+project+'/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%221.20%22%5D'))
        entry=next(f for v in versions for f in v['files'] if f['primary'] and
            ('4.0.' in f['filename'] if project=='libipn' else 'kotlin.1.9.0' in f['filename']))
        data=fetch(entry['url'])
        if hashlib.sha512(data).hexdigest()!=entry['hashes']['sha512']:raise ValueError(project)
        (path.parent/(project+'.jar')).write_bytes(data)
        # Loom's development classpath does not load nested runtime libraries.
        if project=='fabric-language-kotlin':
            import io, zipfile
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                libs=path.parent/'runtime'
                libs.mkdir(exist_ok=True)
                for name in archive.namelist():
                    if name.startswith('META-INF/jars/') and name.endswith('.jar'):
                        (libs/pathlib.Path(name).name).write_bytes(archive.read(name))

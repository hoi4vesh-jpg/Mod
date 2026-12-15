"""Bundle the user's original IPN JAR intact. LibIPN and Kotlin remain external."""
import json, sys, zipfile, pathlib, hashlib
base, ipn, output = map(pathlib.Path,sys.argv[1:])
assert output not in (base,ipn)
with zipfile.ZipFile(ipn) as nested:
    data=json.loads(nested.read('fabric.mod.json'))
    assert data['id']=='inventoryprofilesnext' and data['version']=='1.10.20'
    license_text=nested.read('LICENSE')
    for name in ['Monitor','MonitorP']:
        assert 'org/anti_ad/mc/ipnext/event/ContinuousCraftingHandler$'+name+'.class' in nested.namelist()
path='META-INF/jars/InventoryProfilesNext-fabric-1.20-1.10.20.jar'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(output,'w') as dst:
    meta=json.loads(src.read('fabric.mod.json'))
    assert meta['id']=='craft_assistant'
    meta.setdefault('jars',[]).append({'file':path})
    for key in ('libipn','fabric-language-kotlin'):
        meta['depends'][key]=data['depends'][key]
    for item in src.infolist():
        if item.filename!='fabric.mod.json':dst.writestr(item,src.read(item))
    dst.writestr('fabric.mod.json',json.dumps(meta,indent=2))
    dst.writestr(path,ipn.read_bytes())
    dst.writestr('IPN-LICENSE',license_text)
    dst.writestr('IPN-NOTICE.txt','Inventory Profiles Next 1.10.20 by mirinimi/blackd, AGPL-3. Original unmodified client mod. Source: '+data['contact']['sources'])
with zipfile.ZipFile(output) as dst:
    assert dst.testzip() is None and dst.read(path)==ipn.read_bytes()
    print('Nested IPN verified',hashlib.sha256(dst.read(path)).hexdigest())

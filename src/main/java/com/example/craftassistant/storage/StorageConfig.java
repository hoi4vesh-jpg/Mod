package com.example.craftassistant.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class StorageConfig {
    public record Point(String scope,int x,int y,int z,StorageRules.Category category,boolean dirty,boolean generated) {
        public BlockPos pos() { return new BlockPos(x,y,z); }
    }
    public record Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,StorageRules.Category category,boolean dirty,boolean automatic) {
        public boolean contains(BlockPos p) {
            return p.getX()>=minX && p.getX()<=maxX && p.getY()>=minY && p.getY()<=maxY && p.getZ()>=minZ && p.getZ()<=maxZ;
        }
    }
    private record Data(List<Point> points,List<Zone> zones,boolean compress,boolean walk,boolean fallback,boolean audit) {}
    private final Gson gson=new GsonBuilder().setPrettyPrinting().create();
    private final Path path=FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-storage.json");
    private final List<Point> points=new ArrayList<>();
    private final List<Zone> zones=new ArrayList<>();
    private boolean compress=true;
    private boolean walk=false;
    private boolean fallback=false;
    private boolean audit=true;
    public void load() {
        try {
            if(!Files.isRegularFile(path)) return;
            Data data=gson.fromJson(Files.readString(path),Data.class);
            if(data!=null) {
                if(data.points()!=null) points.addAll(data.points());
                if(data.zones()!=null) zones.addAll(data.zones());
                compress=data.compress();walk=data.walk();fallback=data.fallback();
                // Older config has no audit field. Preserve the default on migration.
                audit=!com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject().has("audit") || data.audit();
            }
        } catch(Exception error) { org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Storage config load failed",error); }
    }
    private void save() {
        try {
            Files.createDirectories(path.getParent());
            Path tmp=path.resolveSibling(path.getFileName()+".tmp");
            Files.writeString(tmp,gson.toJson(new Data(points,zones,compress,walk,fallback,audit)));
            Files.move(tmp,path,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch(Exception error) { org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Storage config save failed",error); }
    }
    public static String scope(MinecraftClient client) {
        if(client.world==null)return "";
        String dimension=client.world.getRegistryKey().getValue().toString();
        var remote=client.getCurrentServerEntry();
        if(remote!=null)return remote.address.toLowerCase(java.util.Locale.ROOT)+"|"+dimension;
        var local=client.getServer();
        if(local==null)return "";
        var save=local.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize();
        return "local:"+save.getFileName()+"|"+dimension;
    }
    public List<Point> points(String scope) { return points.stream().filter(p->p.scope().equals(scope)).toList(); }
    public List<Zone> zones(String scope) { return zones.stream().filter(z->z.scope().equals(scope)).toList(); }
    public boolean compress() { return compress; }
    public void toggleCompress() { compress=!compress;save(); }
    public boolean walk() { return walk; }
    public boolean fallback() { return fallback; }
    public void toggleFallback(){fallback=!fallback;save();}
    public boolean audit(){return audit;}
    public void toggleAudit(){audit=!audit;save();}
    public void toggleWalk() { walk=!walk;save(); }
    public void bind(String scope,BlockPos pos,StorageRules.Category category,boolean dirty) {
        if(scope.isEmpty()) return;
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos));
        points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),category,dirty,false));save();
    }
    public boolean generated(String scope,BlockPos pos){
        return points(scope).stream().anyMatch(p->p.generated()&&p.pos().equals(pos));
    }
    public StorageRules.Category manualDestination(String scope,BlockPos pos){
        var manual=points(scope).stream().filter(p->!p.generated()&&p.pos().equals(pos)).findFirst();
        if(manual.isPresent())return manual.get().dirty()?null:manual.get().category();
        if(zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos)))return null;
        return zones(scope).stream().filter(z->!z.dirty()&&!z.automatic()&&z.contains(pos)).map(Zone::category).findFirst().orElse(null);
    }
    public boolean manualDirty(String scope,BlockPos pos){
        var manual=points(scope).stream().filter(p->!p.generated()&&p.pos().equals(pos)).findFirst();
        return manual.map(Point::dirty).orElseGet(()->zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos)));
    }
    public void applyAssignments(String scope,java.util.Map<BlockPos,StorageRules.Category> assignments,java.util.Set<BlockPos> dirty,java.util.Set<BlockPos> observed){
        points.removeIf(p->p.scope().equals(scope)&&p.generated()&&observed.contains(p.pos()));
        for(var e:assignments.entrySet())if(!excluded(scope,e.getKey())&&!dirty.contains(e.getKey())&&manualDestination(scope,e.getKey())==null&&!manualDirty(scope,e.getKey()))points.add(new Point(scope,e.getKey().getX(),e.getKey().getY(),e.getKey().getZ(),e.getValue(),false,true));
        for(var pos:dirty)if(!excluded(scope,pos)&&manualDestination(scope,pos)==null&&!manualDirty(scope,pos))points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),null,true,true));
        save();
    }
    public boolean resize(Zone original,Zone replacement){
        int index=zones.indexOf(original);if(index<0)return false;zones.set(index,replacement);
        points.removeIf(p->p.generated()&&p.scope().equals(original.scope())&&original.contains(p.pos())&&!replacement.contains(p.pos()));
        save();return true;
    }
    public boolean excluded(String scope,BlockPos pos){return points(scope).stream().anyMatch(p->p.pos().equals(pos)&&!p.dirty()&&p.category()==null);}
    public void protect(String scope,BlockPos pos){
        if(scope.isEmpty())return;
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos));
        points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),null,false,false));save();
    }
    public void unprotect(String scope,BlockPos pos){
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos)&&!p.dirty()&&p.category()==null);save();
    }
    public void unbind(String scope,BlockPos pos){
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos));
        if(zones(scope).stream().anyMatch(z->z.contains(pos)))points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),null,false,false));
        save();
    }
    public void remove(String scope,BlockPos pos) {
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos));save();
    }
    public boolean removeZoneAt(String scope,BlockPos pos){
        var removedZones=zones(scope).stream().filter(z->z.contains(pos)).toList();
        boolean removed=zones.removeAll(removedZones);
        if(removed)points.removeIf(p->p.generated()&&p.scope().equals(scope)&&removedZones.stream().anyMatch(z->z.contains(p.pos()))&&zones(scope).stream().noneMatch(z->z.automatic()&&z.contains(p.pos())));
        if(removed)save();return removed;
    }
    public void clearZones(String scope) { zones.removeIf(z->z.scope().equals(scope));save(); }
    public boolean addZone(String scope,BlockPos a,BlockPos b,StorageRules.Category category) {
        return addZone(scope,a,b,category,false,false);
    }
    public boolean addZone(String scope,BlockPos a,BlockPos b,StorageRules.Category category,boolean dirty,boolean automatic){
        if(scope.isEmpty()||a==null||b==null||(!dirty&&!automatic&&category==null))return false;
        zones.add(new Zone(scope,Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()),category,dirty,automatic));
        save();return true;
    }
    public boolean hasDestination(String scope,StorageRules.Category category) {
        return points(scope).stream().anyMatch(p->!p.dirty()&&p.category()==category)
            || zones(scope).stream().anyMatch(z->!z.dirty()&&!z.automatic()&&z.category()==category);
    }
    public boolean unassigned(String scope,BlockPos pos) {
        // Do not write to the other half of a marked double chest or a marked zone.
        if(points(scope).stream().anyMatch(p->p.pos().getManhattanDistance(pos)<=1))return false;
        return zones(scope).stream().noneMatch(z->z.contains(pos)||z.contains(pos.north())||z.contains(pos.south())||z.contains(pos.east())||z.contains(pos.west()));
    }
    public boolean dirty(String scope,BlockPos pos) {
        // Conservative adjacent exclusion also protects the other half of double chests.
        var explicit=points(scope).stream().filter(p->p.pos().equals(pos)).findFirst();
        if(explicit.isPresent())return explicit.get().dirty();
        return zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos));
    }
    public StorageRules.Category destination(String scope,BlockPos pos) {
        if(dirty(scope,pos)) return null;
        for(var p:points(scope)) if(!p.dirty()&&p.pos().equals(pos)) return p.category();
        for(var z:zones(scope)) if(!z.dirty()&&!z.automatic()&&z.contains(pos)) return z.category();
        return null;
    }
}

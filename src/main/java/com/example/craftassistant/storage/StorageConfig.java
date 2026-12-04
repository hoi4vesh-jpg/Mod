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
    public record Point(String scope,int x,int y,int z,StorageRules.Category category,boolean dirty) {
        public BlockPos pos() { return new BlockPos(x,y,z); }
    }
    public record Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,StorageRules.Category category) {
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
        if(client.world==null || client.getCurrentServerEntry()==null) return "";
        return client.getCurrentServerEntry().address.toLowerCase(java.util.Locale.ROOT)+"|"+client.world.getRegistryKey().getValue();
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
        points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),category,dirty));save();
    }
    public void remove(String scope,BlockPos pos) {
        points.removeIf(p->p.scope().equals(scope)&&p.pos().equals(pos));save();
    }
    public boolean removeZoneAt(String scope,BlockPos pos){
        boolean removed=zones.removeIf(z->z.scope().equals(scope)&&z.contains(pos));
        if(removed)save();return removed;
    }
    public void clearZones(String scope) { zones.removeIf(z->z.scope().equals(scope));save(); }
    public boolean addZone(String scope,BlockPos a,BlockPos b,StorageRules.Category category) {
        if(scope.isEmpty() || Math.abs(a.getX()-b.getX())>31 || Math.abs(a.getY()-b.getY())>15
                || Math.abs(a.getZ()-b.getZ())>31) return false;
        zones.add(new Zone(scope,Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()),category));
        save();return true;
    }
    public boolean hasDestination(String scope,StorageRules.Category category) {
        return points(scope).stream().anyMatch(p->!p.dirty()&&p.category()==category)
            || zones(scope).stream().anyMatch(z->z.category()==category);
    }
    public boolean unassigned(String scope,BlockPos pos) {
        // Do not write to the other half of a marked double chest or a marked zone.
        if(points(scope).stream().anyMatch(p->p.pos().getManhattanDistance(pos)<=1))return false;
        return zones(scope).stream().noneMatch(z->z.contains(pos)||z.contains(pos.north())||z.contains(pos.south())||z.contains(pos.east())||z.contains(pos.west()));
    }
    public boolean dirty(String scope,BlockPos pos) {
        // Conservative adjacent exclusion also protects the other half of double chests.
        return points(scope).stream().anyMatch(p->p.dirty() && p.pos().getManhattanDistance(pos)<=1);
    }
    public StorageRules.Category destination(String scope,BlockPos pos) {
        if(dirty(scope,pos)) return null;
        for(var p:points(scope)) if(!p.dirty()&&p.pos().equals(pos)) return p.category();
        for(var z:zones(scope)) if(z.contains(pos)) return z.category();
        return null;
    }
}

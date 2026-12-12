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
    public record Cell(int x,int y,int z) {
        Cell(BlockPos p){this(p.getX(),p.getY(),p.getZ());}
        public BlockPos pos(){return new BlockPos(x,y,z);}
    }
    public record Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,
                       StorageRules.Category category,boolean dirty,boolean automatic,
                       java.util.Set<Cell> added,java.util.Set<Cell> removed) {
        public Zone {
            added=added==null?java.util.Set.of():java.util.Set.copyOf(added);
            removed=removed==null?java.util.Set.of():java.util.Set.copyOf(removed);
        }
        public Zone(String scope,int x,int y,int z,int ex,int ey,int ez,StorageRules.Category category,boolean dirty,boolean automatic){
            this(scope,x,y,z,ex,ey,ez,category,dirty,automatic,null,null);
        }
        private boolean inside(BlockPos p){
            return p.getX()>=minX && p.getX()<=maxX && p.getY()>=minY && p.getY()<=maxY && p.getZ()>=minZ && p.getZ()<=maxZ;
        }
        public boolean contains(BlockPos p){
            return inside(p)?removed.isEmpty()||!removed.contains(new Cell(p)):!added.isEmpty()&&added.contains(new Cell(p));
        }
        public Zone bounds(int x,int y,int z,int ex,int ey,int ez){
            var box=new Zone(scope,x,y,z,ex,ey,ez,category,dirty,automatic);
            var plus=new java.util.HashSet<>(added);var minus=new java.util.HashSet<>(removed);
            plus.removeIf(c->box.inside(c.pos()));minus.removeIf(c->!box.inside(c.pos()));
            return new Zone(scope,x,y,z,ex,ey,ez,category,dirty,automatic,plus,minus);
        }
        public Zone withBlock(BlockPos p,boolean include){
            if(contains(p)==include)return this;
            var plus=new java.util.HashSet<>(added);var minus=new java.util.HashSet<>(removed);
            Cell cell=new Cell(p);
            if(include){minus.remove(cell);if(!inside(p))plus.add(cell);}
            else{plus.remove(cell);if(inside(p))minus.add(cell);}
            return new Zone(scope,minX,minY,minZ,maxX,maxY,maxZ,category,dirty,automatic,plus,minus);
        }
        public long distanceSquared(BlockPos p){
            long dx=Math.max(0,Math.max(minX-p.getX(),p.getX()-maxX));
            long dy=Math.max(0,Math.max(minY-p.getY(),p.getY()-maxY));
            long dz=Math.max(0,Math.max(minZ-p.getZ(),p.getZ()-maxZ));
            return dx*dx+dy*dy+dz*dz;
        }
        public String corners(){return minX+" "+minY+" "+minZ+" → "+maxX+" "+maxY+" "+maxZ;}
    }
    public static Zone nearest(List<Zone> candidates,BlockPos player){
        Zone best=null;
        for(var z:candidates)if(best==null||z.distanceSquared(player)<=best.distanceSquared(player))best=z;
        return best;
    }
    private Zone picked;
    public void select(Zone zone){picked=zone;}
    public Zone selected(String scope,BlockPos player){
        var options=zones(scope).stream().filter(Zone::automatic).toList();
        return picked!=null&&options.contains(picked)&&picked.distanceSquared(player)<=4096?picked:nearest(options,player);
    }
    public boolean visible(){return showZones;}
    public void visible(boolean value){showZones=value;save();}
    private boolean showZones;
    private record Data(List<Point> points,List<Zone> zones,boolean compress,boolean walk,boolean fallback,boolean audit,boolean showZones) {}
    private final Gson gson=new GsonBuilder().setPrettyPrinting().create();
    private final Path path;
    public StorageConfig(){this(FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-storage.json"));}
    StorageConfig(Path path){this.path=path;}
    private record Index(List<Point> points,List<Zone> zones,java.util.Map<BlockPos,Point> byPos,
                         java.util.Set<StorageRules.Category> destinations){}
    private final java.util.Map<String,Index> indexes=new java.util.HashMap<>();
    private Index index(String scope){
        return indexes.computeIfAbsent(scope,key->{
            var marked=points.stream().filter(p->p.scope().equals(key)).toList();
            var areas=zones.stream().filter(z->z.scope().equals(key)).toList();
            var byPos=new java.util.HashMap<BlockPos,Point>();
            var categories=java.util.EnumSet.noneOf(StorageRules.Category.class);
            for(var p:marked){
                byPos.putIfAbsent(p.pos(),p);
                if(!p.dirty()&&p.category()!=null)categories.add(p.category());
            }
            for(var z:areas)if(!z.dirty()&&!z.automatic()&&z.category()!=null)categories.add(z.category());
            return new Index(marked,areas,byPos,categories);
        });
    }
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
                indexes.clear();points.clear();zones.clear();
                if(data.points()!=null) points.addAll(data.points());
                if(data.zones()!=null) zones.addAll(data.zones());
                showZones=data.showZones();compress=data.compress();walk=data.walk();fallback=data.fallback();
                // Older config has no audit field. Preserve the default on migration.
                audit=!com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject().has("audit") || data.audit();
            }
        } catch(Exception error) { org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Storage config load failed",error); }
    }
    private void save() {
        indexes.clear();
        try {
            Files.createDirectories(path.getParent());
            Path tmp=path.resolveSibling(path.getFileName()+".tmp");
            Files.writeString(tmp,gson.toJson(new Data(points,zones,compress,walk,fallback,audit,showZones)));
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
    public List<Point> points(String scope) { return index(scope).points(); }
    public List<Zone> zones(String scope) { return index(scope).zones(); }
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
        var point=index(scope).byPos().get(pos);return point!=null&&point.generated();
    }
    public StorageRules.Category manualDestination(String scope,BlockPos pos){
        var manual=index(scope).byPos().get(pos);
        if(manual!=null&&!manual.generated())return manual.dirty()?null:manual.category();
        if(zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos)))return null;
        return zones(scope).stream().filter(z->!z.dirty()&&!z.automatic()&&z.contains(pos)).map(Zone::category).findFirst().orElse(null);
    }
    public boolean manualDirty(String scope,BlockPos pos){
        var manual=index(scope).byPos().get(pos);
        return manual!=null&&!manual.generated()?manual.dirty():zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos));
    }
    public void applyAssignments(String scope,java.util.Map<BlockPos,StorageRules.Category> assignments,java.util.Set<BlockPos> dirty,java.util.Set<BlockPos> observed){
        points.removeIf(p->p.scope().equals(scope)&&p.generated()&&observed.contains(p.pos()));
        indexes.clear();
        for(var e:assignments.entrySet())if(!excluded(scope,e.getKey())&&!dirty.contains(e.getKey())&&manualDestination(scope,e.getKey())==null&&!manualDirty(scope,e.getKey()))points.add(new Point(scope,e.getKey().getX(),e.getKey().getY(),e.getKey().getZ(),e.getValue(),false,true));
        for(var pos:dirty)if(!excluded(scope,pos)&&manualDestination(scope,pos)==null&&!manualDirty(scope,pos))points.add(new Point(scope,pos.getX(),pos.getY(),pos.getZ(),null,true,true));
        save();
    }
    public record Role(StorageRules.Category category,boolean dirty,boolean automatic) {
        public String label(){return automatic?"Авто":dirty?"Грязнулька":category==null?"Не трогать":category.label;}
    }
    public boolean resize(Zone original,Zone replacement){return resize(original,replacement,java.util.Map.of());}
    public boolean resize(Zone original,Zone replacement,java.util.Map<BlockPos,Role> roles){
        int index=zones.indexOf(original);if(index<0)return false;zones.set(index,replacement);if(replacement.automatic())picked=replacement;
        points.removeIf(p->p.generated()&&p.scope().equals(original.scope())&&original.contains(p.pos())&&!replacement.contains(p.pos()));
        roles.forEach((pos,role)->{
            if(!replacement.contains(pos))return;
            points.removeIf(p->p.scope().equals(original.scope())&&p.pos().equals(pos));
            if(!role.automatic())points.add(new Point(original.scope(),pos.getX(),pos.getY(),pos.getZ(),role.category(),role.dirty(),false));
        });
        save();return true;
    }
    public boolean excluded(String scope,BlockPos pos){var p=index(scope).byPos().get(pos);return p!=null&&!p.dirty()&&p.category()==null;}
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
        var matches=zones(scope).stream().filter(z->z.contains(pos)).toList();
        if(matches.isEmpty())return false;
        var removedZones=List.of(picked!=null&&matches.contains(picked)?picked:matches.get(matches.size()-1));
        boolean removed=zones.removeAll(removedZones);indexes.clear();
        if(removed)points.removeIf(p->p.generated()&&p.scope().equals(scope)&&removedZones.stream().anyMatch(z->z.contains(p.pos()))&&zones(scope).stream().noneMatch(z->z.automatic()&&z.contains(p.pos())));
        if(removed)save();return removed;
    }
    public void clearZones(String scope) { zones.removeIf(z->z.scope().equals(scope));save(); }
    public boolean addZone(String scope,BlockPos a,BlockPos b,StorageRules.Category category) {
        return addZone(scope,a,b,category,false,false);
    }
    public boolean addZone(String scope,BlockPos a,BlockPos b,StorageRules.Category category,boolean dirty,boolean automatic){
        if(scope.isEmpty()||a==null||b==null||(!dirty&&!automatic&&category==null))return false;
        var zone=new Zone(scope,Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()),category,dirty,automatic);
        if(!zones.contains(zone))zones.add(zone);if(automatic)picked=zone;
        save();return true;
    }
    public boolean hasDestination(String scope,StorageRules.Category category) {
        return index(scope).destinations().contains(category);
    }
    public boolean unassigned(String scope,BlockPos pos) {
        // Do not write to the other half of a marked double chest or a marked zone.
        if(points(scope).stream().anyMatch(p->p.pos().getManhattanDistance(pos)<=1))return false;
        return zones(scope).stream().noneMatch(z->z.contains(pos)||z.contains(pos.north())||z.contains(pos.south())||z.contains(pos.east())||z.contains(pos.west()));
    }
    public boolean dirty(String scope,BlockPos pos) {
        // Conservative adjacent exclusion also protects the other half of double chests.
        var explicit=index(scope).byPos().get(pos);
        if(explicit!=null)return explicit.dirty();
        return zones(scope).stream().anyMatch(z->z.dirty()&&z.contains(pos));
    }
    public StorageRules.Category destination(String scope,BlockPos pos) {
        if(dirty(scope,pos)) return null;
        var point=index(scope).byPos().get(pos);if(point!=null)return point.category();
        for(var z:zones(scope)) if(!z.dirty()&&!z.automatic()&&z.contains(pos)) return z.category();
        return null;
    }
}

package com.example.craftassistant.storage;

import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public final class StorageAssistant {
    public enum Source { INVENTORY, PICKAXE, DIRTY }
    private enum Stage { CHOOSE, OPEN, TRANSFER, WAIT, CLOSE, COMPRESS, PAUSE, WALK }
    private final StorageConfig config=new StorageConfig();
    private final RecipeStore store;
    private final WarehouseWalk walk=new WarehouseWalk();
    private final CraftAutomation compressor;
    private final Set<BlockPos> exhausted=new HashSet<>();
    private final Set<BlockPos> audited=new HashSet<>();
    private final Set<BlockPos> deferredAudits=new HashSet<>();
    private boolean auditIncomplete;
    private boolean auditing,fallbackDeposit;
    private int movedCount;
    private String previousPause="";
    private final Set<BlockPos> blockedDestinations=new HashSet<>();
    private final Set<String> failedCompression=new HashSet<>();
    private Source source;
    private Stage stage;
    private String scope="",status="Ожидание";
    private boolean active,pickaxe,deposit,sourceMoved,pickaxeDone;
    private int delay,slotIndex,pendingSlot;
    private long before;
    private ItemStack pending=ItemStack.EMPTY;
    private BlockPos position;
    private ScreenHandler owned;
    private StorageRules.Category category;
    private String compressionId="";
    public StorageAssistant(RecipeStore store) { this.store=store; compressor=new CraftAutomation(store); }
    public StorageConfig config() { return config; }
    public boolean active() { return active; }
    public String status() { return status; }
    public static boolean container(MinecraftClient c,BlockPos pos) {
        if(c.world==null || pos==null) return false;
        var block=c.world.getBlockState(pos).getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock;
    }
    public static StorageRules.Category category(ItemStack stack) {
        // Server items can masquerade as vanilla items. Never sort or compress NBT items implicitly.
        if(stack.isEmpty() || stack.hasNbt()) return null;
        Identifier id=Registries.ITEM.getId(stack.getItem());
        if(!"minecraft".equals(id.getNamespace())) return null;
        if(stack.isIn(ItemTags.FLOWERS) || stack.isIn(ItemTags.SAPLINGS) || stack.isIn(ItemTags.LEAVES))
            return StorageRules.Category.PLANTS;
        if(stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)) return StorageRules.Category.WOOD;
        StorageRules.Category result=StorageRules.classify(id.getPath());
        if(stack.getMaxCount()<2 && result!=StorageRules.Category.TOOLS && result!=StorageRules.Category.WEAPONS && result!=StorageRules.Category.ARMOR) return null;
        return result==StorageRules.Category.OTHER && stack.getItem().isFood() ? StorageRules.Category.FOOD : result;
    }
    public void start(MinecraftClient c,Source selected) {
        if(c.player==null || c.world==null || StorageConfig.scope(c).isEmpty()) return;
        stop(c); source=selected; scope=StorageConfig.scope(c);
        exhausted.clear();audited.clear();deferredAudits.clear();blockedDestinations.clear();failedCompression.clear();
        movedCount=0;previousPause="";auditing=false;fallbackDeposit=false;
        pickaxeDone=false;active=true;stage=Stage.CHOOSE;delay=4;
        say(c,"Сортировка запущена: "+selected+".");
        c.setScreen(null);
    }
    public void stop(MinecraftClient c) {
        walk.stop(c);
        if(compressor.isActive()) compressor.stop(c);
        if(c.player!=null && owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty())
            c.player.closeHandledScreen();
        if(active) log("STOP moved="+movedCount+" status="+status);
        owned=null;active=false;status="Остановлено";
    }
    private void say(MinecraftClient c,String text) {
        status=text;log(text);if(c.player!=null)c.player.sendMessage(Text.literal("[Storage Assistant] "+text),false);
    }
    private void log(String message){
        try {
            var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
            java.nio.file.Files.createDirectories(dir);
            com.example.craftassistant.diagnostics.DiagnosticTrace.append(dir.resolve("craft-assistant-storage.log"),
                java.time.LocalDateTime.now()+" "+message+"\n",2L*1024*1024);
        } catch(Exception error){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Storage diagnostic write failed",error);}
    }
    private void pause(MinecraftClient c,String text) {
        walk.stop(c);
        if(owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty()) c.player.closeHandledScreen();
        owned=null;stage=Stage.PAUSE;delay=40;
        if(!text.equals(previousPause)){previousPause=text;say(c,text);}else status=text;
    }
    private boolean eligible(ItemStack stack) {
        var cat=category(stack);return cat!=null && (config.hasDestination(scope,cat)||config.fallback());
    }
    private long count(MinecraftClient c,ItemStack wanted) {
        long n=0;for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);if(ItemStack.canCombine(s,wanted)) n+=s.getCount();}return n;
    }
    private boolean space(MinecraftClient c,ItemStack wanted) {
        for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);
            if(s.isEmpty() || (ItemStack.canCombine(s,wanted)&&s.getCount()<s.getMaxCount()))return true;}return false;
    }
    public static BlockPos otherChestHalf(MinecraftClient c,BlockPos pos){
        var state=c.world.getBlockState(pos);
        if(state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE)!=net.minecraft.block.enums.ChestType.SINGLE)
            return pos.offset(ChestBlock.getFacing(state));
        return null;
    }
    private boolean compatibleChest(MinecraftClient c,BlockPos pos){
        BlockPos other=otherChestHalf(c,pos);
        if(other==null)return true;
        if(!c.world.isChunkLoaded(other)||!container(c,other))return false;
        // A double chest with conflicting explicit categories must not be used.
        var left=config.destination(scope,pos);var right=config.destination(scope,other);
        return (left==null||right==null||left==right)
            && !(config.dirty(scope,pos)&&right!=null)
            && !(config.dirty(scope,other)&&left!=null);
    }
    private boolean reach(MinecraftClient c,BlockPos pos) {
        return c.player.squaredDistanceTo(Vec3d.ofCenter(pos))<=20.25 && container(c,pos) && compatibleChest(c,pos)
            && WarehouseWalk.visible(c,c.player.getEyePos(),pos)!=null;
    }
    private List<BlockPos> nearby(MinecraftClient c,StorageRules.Category cat) {
        Set<BlockPos> out=new HashSet<>();
        for(var p:config.points(scope)) if(!p.dirty()&&p.category()==cat&&reach(c,p.pos()))out.add(p.pos());
        if(config.zones(scope).stream().anyMatch(z->z.category()==cat)) {
            BlockPos center=c.player.getBlockPos();
            for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)for(int z=-5;z<=5;z++){
                BlockPos pos=center.add(x,y,z);
                if(reach(c,pos)&&config.destination(scope,pos)==cat)out.add(pos.toImmutable());
            }
        }
        return out.stream().filter(p->!blockedDestinations.contains(p)&&config.destination(scope,p)==cat)
            .sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
    }
    private boolean walkTo(MinecraftClient c,List<BlockPos> points){
        if(!config.walk())return false;
        if(!walk.begin(c,points))return false;
        stage=Stage.WALK;status="Иду по свободному проходу к назначенным контейнерам.";return true;
    }
    private List<BlockPos> warehouseTargets(MinecraftClient c,StorageRules.Category cat){
        Set<BlockPos> points=new HashSet<>();
        for(var p:config.points(scope)) if(!p.dirty()&&p.category()==cat)points.add(p.pos());
        BlockPos center=c.player.getBlockPos();
        for(var zone:config.zones(scope)) {
            if(zone.category()!=cat)continue;
            for(int x=Math.max(zone.minX(),center.getX()-32);x<=Math.min(zone.maxX(),center.getX()+32);x++)
                for(int y=zone.minY();y<=zone.maxY();y++)for(int z=Math.max(zone.minZ(),center.getZ()-32);z<=Math.min(zone.maxZ(),center.getZ()+32);z++){
                    BlockPos pos=new BlockPos(x,y,z);
                    if(c.world.isChunkLoaded(pos)&&container(c,pos))points.add(pos);
                }
        }
        return points.stream().filter(p->!blockedDestinations.contains(p)&&config.destination(scope,p)==cat
            && c.world.isChunkLoaded(p)&&container(c,p)&&Math.abs(p.getY()-center.getY())<=4).toList();
    }
    private boolean openBlock(MinecraftClient c,BlockPos pos,boolean output,StorageRules.Category cat) {
        return openBlock(c,pos,output,cat,false,false);
    }
    private boolean openBlock(MinecraftClient c,BlockPos pos,boolean output,StorageRules.Category cat,boolean audit,boolean reserve) {
        if(c.currentScreen!=null || c.player.currentScreenHandler!=c.player.playerScreenHandler || !reach(c,pos))return false;
        position=pos;deposit=output;category=cat;pickaxe=false;owned=null;slotIndex=0;sourceMoved=false;
        auditing=audit;fallbackDeposit=reserve;auditIncomplete=false;
        BlockHitResult hit=WarehouseWalk.visible(c,c.player.getEyePos(),pos);
        if(hit==null)return false;
        c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
        stage=Stage.OPEN;delay=60;return true;
    }
    private void openPickaxe(MinecraftClient c) {
        if(!store.hasPickaxeStorage() || !(c.player.getMainHandStack().getItem() instanceof PickaxeItem)) {
            pause(c,"Возьми кирку и запомни её хранилище в настройках Craft Assistant.");return;
        }
        boolean sneak=c.player.isSneaking();
        if(!sneak)c.player.networkHandler.sendPacket(new ClientCommandC2SPacket(c.player,ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
        try { c.interactionManager.interactItem(c.player,Hand.MAIN_HAND); }
        finally { if(!sneak)c.player.networkHandler.sendPacket(new ClientCommandC2SPacket(c.player,ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY)); }
        pickaxe=true;deposit=false;position=null;owned=null;slotIndex=0;sourceMoved=false;auditing=false;fallbackDeposit=false;stage=Stage.OPEN;delay=60;
    }
    private int slots(ScreenHandler h) {
        if(h instanceof GenericContainerScreenHandler g)return g.getRows()*9;
        if(h instanceof ShulkerBoxScreenHandler)return 27;
        return 0;
    }
    private boolean validOpen(MinecraftClient c,ScreenHandler h) {
        if(pickaxe) return h instanceof GenericContainerScreenHandler g && c.currentScreen instanceof GenericContainerScreen screen
            && store.matchesPickaxeStorage(screen.getTitle().getString(),g.getRows());
        if(!reach(c,position))return false;
        if(fallbackDeposit){if(!config.fallback()||!config.unassigned(scope,position))return false;
            BlockPos other=otherChestHalf(c,position);
            if(other!=null&&!config.unassigned(scope,other))return false;}
        else if(deposit && config.destination(scope,position)!=category)return false;
        if(auditing){if(config.destination(scope,position)!=category)return false;}
        else if(!deposit && !config.dirty(scope,position))return false;
        var block=c.world.getBlockState(position).getBlock();
        return block instanceof ShulkerBoxBlock ? h instanceof ShulkerBoxScreenHandler : h instanceof GenericContainerScreenHandler;
    }
    private List<BlockPos> nearbyTables(MinecraftClient c,int radius){
        var points=new ArrayList<BlockPos>();BlockPos center=c.player.getBlockPos();
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)for(int y=-2;y<=2;y++){
            BlockPos pos=center.add(x,y,z);
            if(c.world.isChunkLoaded(pos)&&c.world.getBlockState(pos).getBlock() instanceof net.minecraft.block.CraftingTableBlock)
                points.add(pos.toImmutable());
        }
        return points;
    }
    private boolean hasVisibleTable(MinecraftClient c){
        return nearbyTables(c,5).stream().anyMatch(p->WarehouseWalk.visible(c,c.player.getEyePos(),p)!=null);
    }
    private boolean compress(MinecraftClient c) {
        if(!config.compress())return false;
        for(int i=0;i<36;i++) {
            ItemStack stack=c.player.getInventory().getStack(i);
            if(!eligible(stack)||stack.getMaxCount()<2)continue;
            String id=Registries.ITEM.getId(stack.getItem()).getPath(), out=StorageRules.compressed(id);
            if(out==null||failedCompression.contains(id)||count(c,stack)<9)continue;
            // Do not let the recipe identity merge an unapproved server variant.
            boolean unsafe=false;
            for(int j=0;j<36;j++){ItemStack other=c.player.getInventory().getStack(j);
                if(RecipeStore.matches(other,stack)&&!ItemStack.canCombine(other,stack)){unsafe=true;break;}}
            if(unsafe)continue;
            // Compression should not strand a warehouse task at a distant table.
            if(!hasVisibleTable(c)){
                if(config.walk()&&walkTo(c,nearbyTables(c,32)))return true;
                return false;
            }
            ItemStack output=new ItemStack(Registries.ITEM.get(new Identifier("minecraft",out)));
            if(!eligible(output))continue;
            List<RecipeDefinition.Ingredient> ingredients=new ArrayList<>();
            for(int cell=0;cell<9;cell++)ingredients.add(new RecipeDefinition.Ingredient(cell,new ItemStack(stack.getItem())));
            compressionId=id;
            compressor.armQuickCraft(c,new RecipeDefinition(output.getName().getString(),"storage",0,output,ingredients));
            if(compressor.isActive()){stage=Stage.COMPRESS;status="Сжимаю "+stack.getName().getString();return true;}
            failedCompression.add(id);
        }
        return false;
    }
    private boolean protectedPlayerSlot(MinecraftClient c,int inventoryIndex,ItemStack stack){
        if(inventoryIndex==c.player.getInventory().selectedSlot)return true;
        var cat=category(stack);
        return inventoryIndex<9 && (cat==StorageRules.Category.TOOLS||cat==StorageRules.Category.WEAPONS||cat==StorageRules.Category.ARMOR);
    }
    private List<BlockPos> reserves(MinecraftClient c){
        if(!config.fallback())return List.of();
        var out=new ArrayList<BlockPos>();BlockPos center=c.player.getBlockPos();
        for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)for(int z=-5;z<=5;z++){
            BlockPos pos=center.add(x,y,z);
            if(config.unassigned(scope,pos)&&!blockedDestinations.contains(pos)&&reach(c,pos))out.add(pos.toImmutable());
        }
        out.sort(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p))));
        return out;
    }
    private boolean auditNext(MinecraftClient c,boolean allowWalk){
        if(!config.audit())return false;
        Set<BlockPos> candidates=new HashSet<>();
        for(var cat:StorageRules.Category.values())candidates.addAll(warehouseTargets(c,cat));
        // Include full/blocked destinations for repair, not only deposit candidates.
        for(var p:config.points(scope))if(!p.dirty()&&c.world.isChunkLoaded(p.pos())&&container(c,p.pos()))candidates.add(p.pos());
        candidates.removeIf(p->audited.contains(p)||deferredAudits.contains(p)||config.destination(scope,p)==null);
        for(BlockPos pos:candidates)if(reach(c,pos)&&openBlock(c,pos,false,config.destination(scope,pos),true,false))return true;
        return allowWalk && walkTo(c,new ArrayList<>(candidates));
    }
    private void finish(MinecraftClient c,String text){
        long unvisited=config.points(scope).stream().filter(p->!p.dirty()&&!audited.contains(p.pos())).count();
        active=false;say(c,text+" Переносов предметов: "+movedCount+
            (config.audit()&&unvisited>0?"; непроверенных отмеченных сундуков: "+unvisited:"")+
            (!deferredAudits.isEmpty()?"; отложенные проверки: "+deferredAudits.size():"")+".");
    }
    private void choose(MinecraftClient c) {
        if(c.currentScreen!=null || c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
        if(compress(c))return;
        boolean waitingDestination=false;
        Set<StorageRules.Category> unavailableCategories=new HashSet<>();
        for(int i=0;i<36;i++){
            ItemStack stack=c.player.getInventory().getStack(i);
            if(!eligible(stack)||protectedPlayerSlot(c,i,stack))continue;
            var cat=category(stack);var targets=nearby(c,cat);
            if(!targets.isEmpty()){openBlock(c,targets.get(0),true,cat);return;}
            if(!config.hasDestination(scope,cat)){
                var reserve=reserves(c);
                if(!reserve.isEmpty()){openBlock(c,reserve.get(0),true,cat,false,true);return;}
            }
            waitingDestination=true;unavailableCategories.add(cat);
        }
        if(waitingDestination){
            if(auditNext(c,false))return;
            if(config.walk()) {
                List<BlockPos> targets=new ArrayList<>();
                for(var cat:unavailableCategories) targets.addAll(warehouseTargets(c,cat));
                if(walkTo(c,targets))return;
            }
            pause(c,"Нет свободного доступного назначения или ровного маршрута. Подойди к зоне или освободи сундук.");return;
        }
        if(auditNext(c,true))return;
        if(source==Source.INVENTORY){finish(c,"Доступные контейнеры обработаны.");return;}
        if(source==Source.PICKAXE){
            if(pickaxeDone){finish(c,"Доступные ресурсы кирки отсортированы.");return;}
            openPickaxe(c);return;
        }
        var pendingPoints=config.points(scope).stream().filter(p->p.dirty()&&!exhausted.contains(p.pos())).toList();
        for(var p:pendingPoints)if(reach(c,p.pos())){openBlock(c,p.pos(),false,null);return;}
        if(!pendingPoints.isEmpty()){
            if(walkTo(c,pendingPoints.stream().map(StorageConfig.Point::pos).filter(p->c.world.isChunkLoaded(p)&&container(c,p)).toList()))return;
            pause(c,"Подойди к следующему входному сундуку: ровного маршрута нет.");return;
        }
        finish(c,"Входные сундуки обработаны.");
    }
    private void close(MinecraftClient c) {
        if(owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty())c.player.closeHandledScreen();
        if(auditing && position!=null){
            if(auditIncomplete){deferredAudits.add(position);BlockPos other=otherChestHalf(c,position);if(other!=null)deferredAudits.add(other);}
            else if(!sourceMoved){audited.add(position);BlockPos other=otherChestHalf(c,position);if(other!=null)audited.add(other);}
        }
        else if(!deposit){if(pickaxe)pickaxeDone=!sourceMoved;else if(!sourceMoved && position!=null)exhausted.add(position);}
        log("CLOSE pos="+position+" deposit="+deposit+" audit="+auditing+" moved="+sourceMoved);
        owned=null;stage=Stage.CLOSE;delay=4;
    }
    private void transfer(MinecraftClient c) {
        if(owned==null||c.player.currentScreenHandler!=owned||!validOpen(c,owned)||!owned.getCursorStack().isEmpty()){
            pause(c,"Меню изменилось; перенос остановлен.");return;
        }
        int boundary=slots(owned);
        int start=deposit?boundary:0,end=deposit?owned.slots.size():boundary;
        for(int i=Math.max(start,slotIndex);i<end;i++){
            var slot=owned.getSlot(i);ItemStack stack=slot.getStack();
            if(deposit && (slot.inventory!=c.player.getInventory() || slot.getIndex()<0 || slot.getIndex()>=36 || protectedPlayerSlot(c,slot.getIndex(),stack)))continue;
            if(!deposit && slot.inventory==c.player.getInventory())continue;
            if(!eligible(stack)|| (deposit && category(stack)!=category))continue;
            if(auditing && category(stack)==category)continue;
            if(!deposit && !space(c,stack)){if(auditing)auditIncomplete=true;continue;}
            if(fallbackDeposit && config.hasDestination(scope,category(stack)))continue;
            pending=stack.copy();before=count(c,pending);pendingSlot=i;
            c.interactionManager.clickSlot(owned.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);
            stage=Stage.WAIT;delay=30;return;
        }
        close(c);
    }
    public void tick(MinecraftClient c) {
        if(!active)return;
        if(c.player==null||c.world==null||c.interactionManager==null||!scope.equals(StorageConfig.scope(c))){stop(c);return;}
        switch(stage){
            case CHOOSE -> {if(delay>0){delay--;return;}choose(c);}
            case WALK -> {
                var result=walk.tick(c);
                if(result==WarehouseWalk.Result.ARRIVED){stage=Stage.CHOOSE;delay=3;}
                else if(result==WarehouseWalk.Result.BLOCKED)pause(c,"Автоходьба остановлена: маршрут изменился или игрок вмешался.");
            }
            case PAUSE -> {if(--delay<=0){blockedDestinations.clear();stage=Stage.CHOOSE;delay=0;}}
            case COMPRESS -> {
                if(compressor.isActive()){compressor.tick(c);return;}
                if(!compressor.lastError().isEmpty())failedCompression.add(compressionId);
                if(c.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler h){
                    if(!h.getCursorStack().isEmpty()){pause(c,"Закончи возврат предметов с курсора.");return;}
                    c.player.closeHandledScreen();
                }
                stage=Stage.CLOSE;delay=4;
            }
            case OPEN -> {
                ScreenHandler live=c.player.currentScreenHandler;
                if(live!=c.player.playerScreenHandler){
                    if(!validOpen(c,live)){pause(c,"Неизвестный интерфейс; клики не отправлены.");return;}
                    owned=live;stage=Stage.TRANSFER;delay=3;return;
                }
                if(--delay<=0)pause(c,"Сервер не открыл контейнер; повтор после паузы.");
            }
            case TRANSFER -> {if(delay>0){delay--;return;}transfer(c);}
            case WAIT -> {
                if(owned==null||c.player.currentScreenHandler!=owned||!validOpen(c,owned)){pause(c,"Контейнер изменился при переносе.");return;}
                // Allow the ordinary network update to settle before the next shift click.
                if(delay>27){delay--;return;}
                long current=count(c,pending);
                if(deposit?current<before:current>before){
                    sourceMoved=true;slotIndex=pendingSlot;movedCount+=(int)Math.abs(current-before);
                    if(deposit)deferredAudits.clear();
                    log("MOVE pos="+position+" item="+Registries.ITEM.getId(pending.getItem())+" count="+Math.abs(current-before)+" deposit="+deposit+" audit="+auditing);
                    stage=Stage.TRANSFER;delay=1;return;
                }
                if(--delay<=0){
                    if(auditing)auditIncomplete=true;
                    log("TRANSFER_TIMEOUT pos="+position+" item="+Registries.ITEM.getId(pending.getItem())+" slot="+pendingSlot+" deposit="+deposit);
                    if(deposit && position!=null)blockedDestinations.add(position);
                    slotIndex=pendingSlot+1;
                    stage=Stage.TRANSFER;delay=1;
                }
            }
            case CLOSE -> {if(--delay<=0 && c.player.currentScreenHandler==c.player.playerScreenHandler){stage=Stage.CHOOSE;delay=0;}}
        }
    }
}

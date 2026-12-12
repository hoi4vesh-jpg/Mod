package com.example.craftassistant.storage;

import com.example.craftassistant.CraftAssistantClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

public final class StorageEdit {
    public enum Mode { OUTPUT, DIRTY, REMOVE, ZONE, DIRTY_ZONE, AUTO_ZONE, PROTECT }
    private static Mode mode;
    private static StorageRules.Category category=StorageRules.Category.PLANTS;
    private static String scope="";
    private static BlockPos first;
    private static StorageConfig.Zone resizing,original;
    private static final java.util.Map<BlockPos,StorageConfig.Role> roles=new java.util.HashMap<>();
    private static StorageConfig cfg(){return CraftAssistantClient.SORTER.config();}
    public static boolean visible(){return cfg().visible()&&!CraftAssistantClient.STORE.isInterfaceHidden();}
    public static void endResize(){
        if(resizing==null)return;
        var c=MinecraftClient.getInstance();
        if(scope.equals(StorageConfig.scope(c))&&cfg().resize(original,resizing,roles)&&c.player!=null)
            c.player.sendMessage(Text.literal("[Склад] Зона сохранена • "+resizing.corners()),true);
        stop();nextIcons=0;
    }
    public static void toggleVisible(){
        boolean show=!visible();
        if(show)CraftAssistantClient.STORE.setInterfaceHidden(false);
        cfg().visible(show);nextIcons=0;
    }
    public static void resizeInWorld(MinecraftClient c,StorageConfig.Zone zone,StorageConfig.Zone draft){
        if(c.player==null||CraftAssistantClient.SORTER.hasJob()||CraftAssistantClient.FARM.hasJob()
                ||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive())return;
        stop();original=zone;resizing=draft;scope=StorageConfig.scope(c);nextIcons=0;
        java.util.Arrays.fill(pressed,false);c.setScreen(null);
    }
    private static void block(MinecraftClient c,BlockPos pos,boolean include){
        resizing=resizing.withBlock(pos,include);
        var other=StorageAssistant.otherChestHalf(c,pos);
        if(other!=null)resizing=resizing.withBlock(other,include);
        nextIcons=0;
        c.player.sendMessage(Text.literal((include?"Добавлено • ":"Исключено • ")+pos.toShortString()),true);
    }
    public static void role(MinecraftClient c,BlockPos pos,StorageConfig.Role value){
        if(resizing==null||!scope.equals(StorageConfig.scope(c))||!StorageAssistant.container(c,pos))return;
        block(c,pos,true);roles.put(pos,value);
        var other=StorageAssistant.otherChestHalf(c,pos);if(other!=null)roles.put(other,value);
        c.player.sendMessage(Text.literal("Сундук • "+value.label()+" • F7 сохранить"),true);
    }
    private static boolean[] pressed=new boolean[6];
    private static java.util.Set<BlockPos> iconPositions=java.util.Set.of();
    private static long nextIcons;
    private static Object iconWorld;
    public static void tick(MinecraftClient c){
        if(iconWorld!=c.world){iconWorld=c.world;iconPositions=java.util.Set.of();nextIcons=0;}
        if(c.player!=null&&c.world!=null&&(visible()||active())&&System.currentTimeMillis()>=nextIcons){
            nextIcons=System.currentTimeMillis()+1000;
            var config=CraftAssistantClient.SORTER.config();var worldScope=StorageConfig.scope(c);
            var positions=new java.util.HashSet<BlockPos>();
            for(var point:config.points(worldScope))positions.add(point.pos());
            positions.addAll(ZoneDiscovery.find(c,config.zones(worldScope)).containers());
            if(resizing!=null)positions.addAll(ZoneDiscovery.find(c,java.util.List.of(resizing)).containers());
            iconPositions=java.util.Set.copyOf(positions);
        }
        if(resizing==null||c.player==null||!scope.equals(StorageConfig.scope(c))||c.currentScreen!=null)return;
        if(net.minecraft.client.util.InputUtil.isKeyPressed(c.getWindow().getHandle(),257)){endResize();return;}
        int[] keys={262,263,265,264,266,267};
        var forward=c.player.getHorizontalFacing();
        var dirs=new net.minecraft.util.math.Direction[]{forward.rotateYClockwise(),forward.rotateYCounterclockwise(),forward,forward.getOpposite(),net.minecraft.util.math.Direction.UP,net.minecraft.util.math.Direction.DOWN};
        for(int i=0;i<keys.length;i++){
            boolean down=net.minecraft.client.util.InputUtil.isKeyPressed(c.getWindow().getHandle(),keys[i]);
            if(down&&!pressed[i])adjustWorld(c,dirs[i],net.minecraft.client.gui.screen.Screen.hasShiftDown()?-1:1,net.minecraft.client.gui.screen.Screen.hasControlDown()?5:1);
            pressed[i]=down;
        }
    }
    private static void adjustWorld(MinecraftClient c,net.minecraft.util.math.Direction dir,int sign,int step){
        var z=resizing;int[] a={z.minX(),z.minY(),z.minZ(),z.maxX(),z.maxY(),z.maxZ()};
        int axis=switch(dir.getAxis()){case X->0;case Y->1;case Z->2;};boolean positive=dir.getDirection()==net.minecraft.util.math.Direction.AxisDirection.POSITIVE;
        int i=axis+(positive?3:0);int delta=step*sign*(positive?1:-1);a[i]=positive?Math.max(a[axis],a[i]+delta):Math.min(a[axis+3],a[i]+delta);
        resizing=z.bounds(a[0],a[1],a[2],a[3],a[4],a[5]);nextIcons=0;
    }
    public static boolean active(){return mode!=null||resizing!=null;}
    public static Mode mode(){return mode;}
    public static void selectCategory(StorageRules.Category selected){if(category!=selected){category=selected;first=null;}}
    private static boolean zoneMode(){return mode==Mode.ZONE||mode==Mode.DIRTY_ZONE||mode==Mode.AUTO_ZONE;}
    private static int editColor(){return mode==Mode.PROTECT?0x777777:mode==Mode.DIRTY||mode==Mode.DIRTY_ZONE?0xFFAA44:mode==Mode.AUTO_ZONE?0x62C7FA:category.color();}
    public static void stop(){roles.clear();original=null;mode=null;first=null;resizing=null;scope="";}
    public static void start(MinecraftClient c,Mode selected,StorageRules.Category cat){
        if(c.player==null||StorageConfig.scope(c).isEmpty()||CraftAssistantClient.FARM.hasJob())return;
        com.example.craftassistant.farm.FarmEdit.stop();
        if(CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()||CraftAssistantClient.SORTER.hasJob())return;
        stop();mode=selected;category=cat;scope=StorageConfig.scope(c);first=null;c.setScreen(null);
        c.player.sendMessage(Text.literal("[Склад] ПКМ — назначить, ЛКМ — удалить, F7 — меню, Num1 — выход."),false);
    }
    private static String label(){
        return switch(mode){case OUTPUT -> "Склад: "+category.label;case DIRTY -> "Грязнулька";case REMOVE -> "Удаление";case ZONE -> "Зона: "+category.label;case DIRTY_ZONE -> "Зона грязнулек";case AUTO_ZONE -> "Автозона";case PROTECT -> "Не трогать";};
    }
    public static void register(){
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player,world,hand,pos,direction)->{
            var mc=MinecraftClient.getInstance();if(!world.isClient||player!=mc.player||!active()||!scope.equals(StorageConfig.scope(mc)))return ActionResult.PASS;
            if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
            var cfg=CraftAssistantClient.SORTER.config();
            if(resizing!=null){block(mc,pos.toImmutable(),false);return ActionResult.FAIL;}
            if(mode==Mode.PROTECT){var marked=cfg.excluded(scope,pos)?pos:pos.offset(direction);cfg.unprotect(scope,marked);var other=StorageAssistant.otherChestHalf(mc,marked);if(other!=null)cfg.unprotect(scope,other);}
            else if(zoneMode()||mode==Mode.REMOVE){if(first!=null){first=null;}else cfg.removeZoneAt(scope,pos);}
            else {var marked=cfg.points(scope).stream().anyMatch(p->p.pos().equals(pos))?pos:pos.offset(direction);cfg.unbind(scope,marked);var other=StorageAssistant.otherChestHalf(mc,marked);if(other!=null)cfg.unbind(scope,other);}
            player.sendMessage(Text.literal("[Склад] Разметка снята."),true);return ActionResult.FAIL;
        });
        UseBlockCallback.EVENT.register((player,world,hand,hit)->{
            MinecraftClient c=MinecraftClient.getInstance();
            if(!world.isClient||player!=c.player||!active()||!scope.equals(StorageConfig.scope(c)))return ActionResult.PASS;
            if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
            var cfg=CraftAssistantClient.SORTER.config();BlockPos pos=hit.getBlockPos().toImmutable();
            if(resizing!=null){
                if(player.isSneaking()&&StorageAssistant.container(c,pos))
                    c.setScreen(new com.example.craftassistant.ui.ChestRoleScreen(pos));
                else block(c,pos,true);
                return ActionResult.FAIL;
            }
            if(zoneMode()){
                if(first==null){first=pos;player.sendMessage(Text.literal("[Склад] Первый угол выбран."),true);}
                else {boolean ok=cfg.addZone(scope,first,pos,mode==Mode.ZONE?category:null,mode==Mode.DIRTY_ZONE,mode==Mode.AUTO_ZONE);if(ok&&!visible())toggleVisible();first=null;player.sendMessage(Text.literal(ok?"Зона сохранена":"Не удалось сохранить зону"),true);}
            } else if(StorageAssistant.container(c,pos)){
                BlockPos other=StorageAssistant.otherChestHalf(c,pos);
                if(mode==Mode.PROTECT){cfg.protect(scope,pos);if(other!=null)cfg.protect(scope,other);}
                else if(mode==Mode.REMOVE){cfg.unbind(scope,pos);if(other!=null)cfg.unbind(scope,other);}
                else {cfg.bind(scope,pos,mode==Mode.DIRTY?null:category,mode==Mode.DIRTY);if(other!=null)cfg.bind(scope,other,mode==Mode.DIRTY?null:category,mode==Mode.DIRTY);}
                player.sendMessage(Text.literal("[Склад] "+label()+": "+pos.toShortString()),true);
            }
            if(mode==Mode.REMOVE&&cfg.removeZoneAt(scope,pos))player.sendMessage(Text.literal("[Склад] Зона удалена."),true);
            return ActionResult.FAIL; // editing does not open or modify the container
        });
        HudRenderCallback.EVENT.register((ctx,tickDelta)->{
        if(CraftAssistantClient.STORE.isInterfaceHidden()&&!active())return;
            var c=MinecraftClient.getInstance();
            if(resizing!=null&&scope.equals(StorageConfig.scope(c))){
                ctx.fill(5,5,292,82,0xCC17202C);
                ctx.drawTextWithShadow(c.textRenderer,"ГРАНИЦЫ • "+(resizing.maxX()-resizing.minX()+1)+" × "+(resizing.maxY()-resizing.minY()+1)+" × "+(resizing.maxZ()-resizing.minZ()+1),8,8,0xFF62C7FA);
                ctx.drawTextWithShadow(c.textRenderer,"Стрелки: в стороны | PgUp/PgDn: высота",8,20,0xFFFFFFFF);
                ctx.drawTextWithShadow(c.textRenderer,"Shift — сузить • Ctrl — шаг 5",8,32,0xFFFFFFFF);
                ctx.drawTextWithShadow(c.textRenderer,"ПКМ + блок • ЛКМ − блок • Shift+ПКМ роль",8,44,0xFFFFFFFF);
                ctx.drawTextWithShadow(c.textRenderer,"Enter / F7 сохранить • Num1 отменить",8,56,0xFF98F2BC);
                String info=resizing.corners();
                if(c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult h&&StorageAssistant.container(c,h.getBlockPos())){
                    var p=h.getBlockPos();var cat=cfg().destination(scope,p);
                    info=p.toShortString()+" • "+(!resizing.contains(p)?"Исключён":roles.containsKey(p)?roles.get(p).label():cfg().excluded(scope,p)?"Не трогать":cfg().dirty(scope,p)?"Грязнулька":cat==null?"Авто":cat.label);
                }
                ctx.drawTextWithShadow(c.textRenderer,info,8,68,0xFFFFD466);return;
            }
            if(!active()){
                var sorter=CraftAssistantClient.SORTER;
                if(sorter.hasJob()){
                    var target=sorter.target();
                    String line=target==null?sorter.status():sorter.purpose()+" • "+target.toShortString()+" • "+
                        Math.round(c.player.getPos().distanceTo(net.minecraft.util.math.Vec3d.ofCenter(target)))+" м";
                    ctx.fill(5,60,Math.min(c.getWindow().getScaledWidth()-4,c.textRenderer.getWidth(line)+14),75,0xDC17202C);
                    ctx.drawTextWithShadow(c.textRenderer,c.textRenderer.trimToWidth(line,c.getWindow().getScaledWidth()-18),8,63,0xFFFFD466);
                }
                if(sorter.showProgress(c)){
                    int x=8,y=8;ctx.fill(x-3,y-3,x+214,y+35,0xCC17202C);
                    ctx.drawTextWithShadow(c.textRenderer,"СКЛАД • "+sorter.surveyedCount()+"/"+sorter.discoveredCount(),x,y,0xFFE2F2FF);
                    ctx.drawTextWithShadow(c.textRenderer,sorter.layoutReady()?"Цвета: назначенные категории":"Жёлтый: ожидает | зелёный: проверен",x,y+12,0xFFB4DBCC);
                    ctx.drawTextWithShadow(c.textRenderer,sorter.suspended()?"Пауза • F7 — продолжить":sorter.layoutReady()?"Распределение • F7":"Инвентаризация • F7",x,y+24,0xFF62C7FA);
                    if(sorter.layoutReady()&&c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit&&StorageAssistant.container(c,hit.getBlockPos())){
                        var cat=sorter.categoryAt(hit.getBlockPos());
                        if(cat!=null){ctx.fill(x-3,y+36,x+214,y+49,0xCC17202C);ctx.drawTextWithShadow(c.textRenderer,(sorter.temporaryAt(hit.getBlockPos())?"Буфер • ":"Склад • ")+cat.label,x,y+38,0xFF000000|cat.color());}
                    }
                }
                return;
            }
            if(!scope.equals(StorageConfig.scope(c)))return;
            int color=editColor();
            ctx.drawTextWithShadow(c.textRenderer,"СКЛАД • "+label(),8,8,0xFF000000|color);
            ctx.drawTextWithShadow(c.textRenderer,zoneMode()&&first!=null?"ПКМ — второй угол":"ПКМ — добавить | ЛКМ — удалить | F7 — меню",8,20,0xFFFFFFFF);
        });
        WorldRenderEvents.LAST.register(context->{
            var c=MinecraftClient.getInstance();
            if(c.world==null||c.player==null)return;
            var sc=StorageConfig.scope(c);
            var sorter=CraftAssistantClient.SORTER;
            var draft=c.currentScreen instanceof com.example.craftassistant.ui.ZoneResizeScreen editor
                    ?editor.draft():resizing;
            if(draft!=null&&!draft.scope().equals(sc))return;
            if(draft==null&&!active()&&!visible()&&(CraftAssistantClient.STORE.isInterfaceHidden()||!sorter.hasJob()))return;
            var selected=draft!=null?draft:sorter.jobZone()!=null?sorter.jobZone():cfg().selected(sc,c.player.getBlockPos());
            var matrices=context.matrixStack();var cam=context.camera().getPos();
            matrices.push();matrices.translate(-cam.x,-cam.y,-cam.z);
            var matrix=matrices.peek().getPositionMatrix();
            var out=Tessellator.getInstance().getBuffer();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            try{
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                out.begin(VertexFormat.DrawMode.DEBUG_LINES,VertexFormats.POSITION_COLOR);
                var zones=draft!=null?java.util.List.of(draft):cfg().zones(sc);
                for(var z:zones){
                    if(z.distanceSquared(c.player.getBlockPos())>16384)continue;
                    boolean focus=z.equals(selected);
                    int color=focus?0x55EBFF:z.dirty()?0xFFAA44:z.automatic()?0x609FC9:z.category().color();
                    outline(out,matrix,new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+1,z.maxZ()+1).expand(.018),color,focus?240:95);
                    for(var cell:z.added())outline(out,matrix,new Box(cell.pos()).expand(.03),0x51FC99,230);
                    for(var cell:z.removed())outline(out,matrix,new Box(cell.pos()).expand(.035),0xFF5858,240);
                }
                if(first!=null&&zoneMode()&&c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit){
                    var b=hit.getBlockPos();
                    outline(out,matrix,new Box(Math.min(first.getX(),b.getX()),Math.min(first.getY(),b.getY()),Math.min(first.getZ(),b.getZ()),
                            Math.max(first.getX(),b.getX())+1,Math.max(first.getY(),b.getY())+1,Math.max(first.getZ(),b.getZ())+1),editColor(),255);
                }
                if(selected!=null)for(var pos:iconPositions){
                    if(selected.contains(pos)&&pos.getSquaredDistance(c.player.getBlockPos())<=1024&&StorageAssistant.container(c,pos))
                        outline(out,matrix,new Box(pos).expand(.015),cfg().excluded(sc,pos)?0xFF5252:0x55EBFF,draft!=null?170:85);
                }
                if(sorter.target()!=null)outline(out,matrix,new Box(sorter.target()).expand(.07),0xFFD043,255);
                BufferRenderer.drawWithGlobalProgram(out.end());
            }finally{
                RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.disableBlend();matrices.pop();
            }
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context->{
        if(CraftAssistantClient.STORE.isInterfaceHidden()&&!active())return;
            var c=MinecraftClient.getInstance();
            if(c.player==null||context.consumers()==null)return;
            boolean visible=visible();
            var sorter=CraftAssistantClient.SORTER;boolean progress=sorter.showProgress(c);
            boolean edit=active()&&scope.equals(StorageConfig.scope(c));
            boolean resizingNow=resizing!=null&&scope.equals(StorageConfig.scope(c));
            var route=sorter.routePreview();
            if(!progress&&!edit&&!visible&&!resizingNow&&route.isEmpty())return;
            String renderScope=StorageConfig.scope(c);
            var cfg=CraftAssistantClient.SORTER.config();
            var matrices=context.matrixStack();var camera=context.camera().getPos();
            matrices.push();matrices.translate(-camera.x,-camera.y,-camera.z);
            var vertices=context.consumers().getBuffer(RenderLayer.getLines());
            if(progress)for(var entry:sorter.surveyColors().entrySet()){
                if(c.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(entry.getKey()))<=4096)draw(matrices,vertices,new Box(entry.getKey()).expand(.025),entry.getValue());
            }
            if(edit||visible)for(var point:cfg.points(renderScope)){
                if(c.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(point.pos()))>4096)continue;
                int color=point.dirty()?0xFFAA44:point.category()==null?0x777777:point.category().color();
                draw(matrices,vertices,new Box(point.pos()).expand(0.01),color);
            }
            if(edit||visible)for(var zone:cfg.zones(renderScope)){
                if(resizingNow)continue;
                var box=new Box(zone.minX(),zone.minY(),zone.minZ(),zone.maxX()+1,zone.maxY()+1,zone.maxZ()+1);
                if(box.expand(128).contains(c.player.getPos()))draw(matrices,vertices,box,zone.dirty()?0xFFAA44:zone.automatic()?0x62C7FA:zone.category().color());
            }
            if(resizingNow){var z=resizing;draw(matrices,vertices,new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+1,z.maxZ()+1),0x62C7FA);}
            for(int i=1;i<route.size();i++){
                var a=route.get(i-1);var b=route.get(i);int count=Math.max(1,(int)Math.ceil(a.distanceTo(b)*8));
                for(int k=0;k<=count;k++){var v=a.lerp(b,k/(double)count);draw(matrices,vertices,new Box(v.x-.045,v.y-.025,v.z-.045,v.x+.045,v.y+.025,v.z+.045),0x62C7FA);}
            }
            if(edit&&first!=null)draw(matrices,vertices,new Box(first).expand(0.025),editColor());
            if(edit||visible){
                var seen=new java.util.HashSet<BlockPos>();
                for(var pos:iconPositions){
                    if(c.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos))>1024||!c.world.isChunkLoaded(pos)||!StorageAssistant.container(c,pos)||!seen.add(pos))continue;
                    var other=StorageAssistant.otherChestHalf(c,pos);
                    if(other!=null)seen.add(other);
                    var center=net.minecraft.util.math.Vec3d.ofCenter(pos);
                    if(other!=null)center=center.lerp(net.minecraft.util.math.Vec3d.ofCenter(other),.5);
                    var cat=cfg.destination(renderScope,pos);boolean excluded=cfg.excluded(renderScope,pos)||(other!=null&&cfg.excluded(renderScope,other));
                    boolean dirty=cfg.dirty(renderScope,pos)||(other!=null&&cfg.dirty(renderScope,other));
                    if(resizingNow&&!resizing.contains(pos))continue;
                    if(cat==null&&other!=null)cat=cfg.destination(renderScope,other);
                    if(roles.containsKey(pos)){var role=roles.get(pos);cat=role.category();dirty=role.dirty();excluded=!role.automatic()&&cat==null&&!dirty;}
                    if(cat==null&&!excluded&&!dirty)continue;
                    var item=excluded?new net.minecraft.item.ItemStack(net.minecraft.item.Items.BARRIER):dirty?new net.minecraft.item.ItemStack(net.minecraft.item.Items.HOPPER):com.example.craftassistant.ui.StorageScreen.icon(cat);
                    matrices.push();
                    var toward=camera.subtract(center).normalize().multiply(.57);
                    matrices.translate(center.x+toward.x,center.y+toward.y,center.z+toward.z);
                    matrices.multiply(context.camera().getRotation());matrices.scale(.42f,.42f,.42f);
                    c.getItemRenderer().renderItem(item,net.minecraft.client.render.model.json.ModelTransformationMode.GUI,0xF000F0,net.minecraft.client.render.OverlayTexture.DEFAULT_UV,matrices,context.consumers(),c.world,0);
                    matrices.pop();
                }
            }
            matrices.pop();
        });
    }
    private static void outline(BufferBuilder out,org.joml.Matrix4f matrix,Box box,int rgb,int alpha){
        for(int axis=1;axis<=4;axis*=2)for(int corner=0;corner<8;corner++)if((corner&axis)==0){
            for(int i=0;i<2;i++){
                int v=corner|axis*i;
                out.vertex(matrix,(float)((v&1)==0?box.minX:box.maxX),(float)((v&2)==0?box.minY:box.maxY),
                        (float)((v&4)==0?box.minZ:box.maxZ)).color(rgb>>16&255,rgb>>8&255,rgb&255,alpha).next();
            }
        }
    }
    private static void draw(net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,Box box,int color){
        WorldRenderer.drawBox(matrices,vertices,box,((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1f);
    }
}

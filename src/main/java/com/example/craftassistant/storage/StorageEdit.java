package com.example.craftassistant.storage;

import com.example.craftassistant.CraftAssistantClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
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
    public enum Mode { OUTPUT, DIRTY, REMOVE, ZONE, DIRTY_ZONE, AUTO_ZONE }
    private static Mode mode;
    private static StorageRules.Category category=StorageRules.Category.PLANTS;
    private static String scope="";
    private static BlockPos first;
    public static boolean active(){return mode!=null;}
    public static Mode mode(){return mode;}
    public static void selectCategory(StorageRules.Category selected){if(category!=selected){category=selected;first=null;}}
    private static boolean zoneMode(){return mode==Mode.ZONE||mode==Mode.DIRTY_ZONE||mode==Mode.AUTO_ZONE;}
    private static int editColor(){return mode==Mode.DIRTY||mode==Mode.DIRTY_ZONE?0xFFAA44:mode==Mode.AUTO_ZONE?0x62C7FA:category.color();}
    public static void stop(){mode=null;first=null;scope="";}
    public static void start(MinecraftClient c,Mode selected,StorageRules.Category cat){
        if(c.player==null||StorageConfig.scope(c).isEmpty())return;
        if(CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()||CraftAssistantClient.SORTER.hasJob())return;
        mode=selected;category=cat;scope=StorageConfig.scope(c);first=null;c.setScreen(null);
        c.player.sendMessage(Text.literal("[Склад] ПКМ — назначить, ЛКМ — удалить, F7 — меню, Num1 — выход."),false);
    }
    private static String label(){
        return switch(mode){case OUTPUT -> "Склад: "+category.label;case DIRTY -> "Грязнулька";case REMOVE -> "Удаление";case ZONE -> "Зона: "+category.label;case DIRTY_ZONE -> "Зона грязнулек";case AUTO_ZONE -> "Автозона";};
    }
    public static void register(){
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player,world,hand,pos,direction)->{
            var mc=MinecraftClient.getInstance();if(!world.isClient||player!=mc.player||!active()||!scope.equals(StorageConfig.scope(mc)))return ActionResult.PASS;
            if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
            var cfg=CraftAssistantClient.SORTER.config();
            if(zoneMode()||mode==Mode.REMOVE){if(first!=null){first=null;}else cfg.removeZoneAt(scope,pos);}
            else if(StorageAssistant.container(mc,pos)){cfg.unbind(scope,pos);var other=StorageAssistant.otherChestHalf(mc,pos);if(other!=null)cfg.unbind(scope,other);}
            player.sendMessage(Text.literal("[Склад] Разметка снята."),true);return ActionResult.FAIL;
        });
        UseBlockCallback.EVENT.register((player,world,hand,hit)->{
            MinecraftClient c=MinecraftClient.getInstance();
            if(!world.isClient||player!=c.player||!active()||!scope.equals(StorageConfig.scope(c)))return ActionResult.PASS;
            if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
            var cfg=CraftAssistantClient.SORTER.config();BlockPos pos=hit.getBlockPos().toImmutable();
            if(zoneMode()){
                if(first==null){first=pos;player.sendMessage(Text.literal("[Склад] Первый угол выбран."),true);}
                else {boolean ok=cfg.addZone(scope,first,pos,mode==Mode.ZONE?category:null,mode==Mode.DIRTY_ZONE,mode==Mode.AUTO_ZONE);first=null;player.sendMessage(Text.literal(ok?"Зона сохранена":"Не удалось сохранить зону"),true);}
            } else if(StorageAssistant.container(c,pos)){
                BlockPos other=StorageAssistant.otherChestHalf(c,pos);
                if(mode==Mode.REMOVE){cfg.unbind(scope,pos);if(other!=null)cfg.unbind(scope,other);}
                else {cfg.bind(scope,pos,mode==Mode.DIRTY?null:category,mode==Mode.DIRTY);if(other!=null)cfg.bind(scope,other,mode==Mode.DIRTY?null:category,mode==Mode.DIRTY);}
                player.sendMessage(Text.literal("[Склад] "+label()+": "+pos.toShortString()),true);
            }
            if(mode==Mode.REMOVE&&cfg.removeZoneAt(scope,pos))player.sendMessage(Text.literal("[Склад] Зона удалена."),true);
            return ActionResult.FAIL; // editing does not open or modify the container
        });
        HudRenderCallback.EVENT.register((ctx,tickDelta)->{
            var c=MinecraftClient.getInstance();
            if(!active()){
                var sorter=CraftAssistantClient.SORTER;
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
        WorldRenderEvents.AFTER_ENTITIES.register(context->{
            var c=MinecraftClient.getInstance();
            if(c.player==null||context.consumers()==null)return;
            var sorter=CraftAssistantClient.SORTER;boolean progress=sorter.showProgress(c);
            if(!progress&&(!active()||!scope.equals(StorageConfig.scope(c))))return;
            String renderScope=StorageConfig.scope(c);
            var cfg=CraftAssistantClient.SORTER.config();
            var matrices=context.matrixStack();var camera=context.camera().getPos();
            matrices.push();matrices.translate(-camera.x,-camera.y,-camera.z);
            var vertices=context.consumers().getBuffer(RenderLayer.getLines());
            if(progress)for(var entry:sorter.surveyColors().entrySet()){
                if(c.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(entry.getKey()))<=4096)draw(matrices,vertices,new Box(entry.getKey()).expand(.025),entry.getValue());
            }
            if(active())for(var point:cfg.points(renderScope)){
                if(c.player.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(point.pos()))>4096)continue;
                int color=point.dirty()?0xFFAA44:point.category()==null?0x777777:point.category().color();
                draw(matrices,vertices,new Box(point.pos()).expand(0.01),color);
            }
            for(var zone:cfg.zones(renderScope)){
                var box=new Box(zone.minX(),zone.minY(),zone.minZ(),zone.maxX()+1,zone.maxY()+1,zone.maxZ()+1);
                if(box.expand(128).contains(c.player.getPos()))draw(matrices,vertices,box,zone.dirty()?0xFFAA44:zone.automatic()?0x62C7FA:zone.category().color());
            }
            if(active()&&first!=null)draw(matrices,vertices,new Box(first).expand(0.025),editColor());
            matrices.pop();
        });
    }
    private static void draw(net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,Box box,int color){
        WorldRenderer.drawBox(matrices,vertices,box,((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1f);
    }
}

package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.storage.StorageAssistant;
import com.example.craftassistant.storage.StorageConfig;
import com.example.craftassistant.storage.StorageEdit;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

/** Ordered bindings scoped to an exact recipe and the world where editing started. */
public final class CraftChestPicker {
    private CraftChestPicker() {}
    private record Selection(String scope, RecipeDefinition recipe, Runnable back) {}
    private static Selection edit;

    public static boolean active() { return edit!=null; }
    public static void cancel() { edit=null; }
    private static boolean valid(MinecraftClient client) {
        return edit!=null && client.player!=null && client.world!=null
                && client.player.currentScreenHandler==client.player.playerScreenHandler
                && edit.scope().equals(StorageConfig.scope(client));
    }

    public static void begin(MinecraftClient client, RecipeDefinition recipe, Runnable back) {
        if(client.player==null || client.world==null || recipe==null || CraftAssistantClient.AUTOMATION.isActive()
                || CraftAssistantClient.QUICK_AUTOMATION.isActive() || CraftAssistantClient.FARM.active()
                || CraftAssistantClient.SORTER.active()) return;
        if(client.player.currentScreenHandler!=client.player.playerScreenHandler){
            if(!client.player.currentScreenHandler.getCursorStack().isEmpty()){
                client.player.sendMessage(Text.literal("Сначала убери предмет с курсора."),false);
                return;
            }
            client.player.closeHandledScreen();
        }
        StorageEdit.stop();
        com.example.craftassistant.farm.FarmEdit.stopForHotkey();
        edit=new Selection(StorageConfig.scope(client),recipe,back);
        client.setScreen(null);
    }

    public static void back(MinecraftClient client) {
        Runnable resume=valid(client)?edit.back():null;
        cancel();
        if(resume!=null)resume.run();
    }

    public static void tick(MinecraftClient client) {
        if(!valid(client)||client.currentScreen!=null) cancel();
    }

    private static BlockPos aimed(MinecraftClient client) {
        return client.crosshairTarget instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                ? hit.getBlockPos():null;
    }

    private static java.util.List<BlockPos> pinned() {
        return CraftAssistantClient.STORE.craftChests(edit.scope(),edit.recipe());
    }

    static boolean sameSupply(MinecraftClient client,BlockPos pos,BlockPos pin) {
        return pin!=null && (pin.equals(pos)||pin.equals(StorageAssistant.otherChestHalf(client,pos)));
    }

    public static void select(MinecraftClient client,BlockPos pos,boolean bind) {
        if(client.player==null||!valid(client)||client.currentScreen!=null){cancel();return;}
        var old=pos==null?null:pinned().stream().filter(p->sameSupply(client,pos,p)).findFirst().orElse(null);
        if(pos==null || (bind?!CraftAutomation.validSupply(client,pos):old==null)){
            client.player.sendMessage(Text.literal(bind?"Наведи прицел на доступный сундук, бочку или шалкер."
                    :"Нажми ЛКМ на привязанном сундуке. Снять привязку можно и через меню."),true);
            return;
        }
        if(bind && old==null)CraftAssistantClient.STORE.bindCraftChest(edit.scope(),edit.recipe(),pos);
        if(!bind)CraftAssistantClient.STORE.removeCraftChest(edit.scope(),edit.recipe(),old);
        client.player.sendMessage(Text.literal("Выбрано сундуков "+pinned().size()+" • Esc для выхода"),true);
    }

    public static boolean mouse(long window,int button,int action) {
        if(!active() || action!=GLFW.GLFW_PRESS ||
                (button!=GLFW.GLFW_MOUSE_BUTTON_RIGHT&&button!=GLFW.GLFW_MOUSE_BUTTON_LEFT)) return false;
        var client=MinecraftClient.getInstance();
        if(client.getWindow().getHandle()!=window||client.currentScreen!=null)return false;
        select(client,aimed(client),button==GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        return true;
    }

    public static void register() {
        HudRenderCallback.EVENT.register((ctx,delta)->{
            var client=MinecraftClient.getInstance();
            if(!valid(client)||client.currentScreen!=null)return;
            int center=client.getWindow().getScaledWidth()/2;
            var text=client.textRenderer;
            var pins=pinned();
            int half=Math.min(176,center-5);
            ctx.fill(center-half,6,center+half,47,0xDE101D27);
            ctx.drawCenteredTextWithShadow(text,text.trimToWidth(edit.recipe().label()+" • "+
                    (pins.isEmpty()?"Автопоиск":"Выбрано "+pins.size()),half*2-6),center,10,0xFFFFCB65);
            ctx.drawCenteredTextWithShadow(text,"ПКМ +    ЛКМ −    Esc Готово",center,22,0xFFFFFFFF);
            var pos=aimed(client);
            boolean accessible=pos!=null && CraftAutomation.validSupply(client,pos);
            ctx.drawCenteredTextWithShadow(text,accessible?"Сундук • "+pos.toShortString():"Наведи прицел на контейнер",
                    center,34,accessible?0xFF76FFCC:0xFFCCDAE6);
        });
        WorldRenderEvents.LAST.register(context->{
            var client=MinecraftClient.getInstance();
            if(!valid(client)||client.currentScreen!=null)return;
            var pins=pinned();var pos=aimed(client);
            var matrices=context.matrixStack();var cam=context.camera().getPos();
            matrices.push();matrices.translate(-cam.x,-cam.y,-cam.z);
            var out=Tessellator.getInstance().getBuffer();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            try {
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                out.begin(VertexFormat.DrawMode.DEBUG_LINES,VertexFormats.POSITION_COLOR);
                var matrix=matrices.peek().getPositionMatrix();
                for(var pin:pins)if(pin.getSquaredDistance(client.player.getBlockPos())<4096){
                    StorageEdit.outline(out,matrix,new Box(pin).expand(.035),0xFFBD35,255);
                    var other=StorageAssistant.otherChestHalf(client,pin);
                    if(other!=null)StorageEdit.outline(out,matrix,new Box(other).expand(.035),0xFFBD35,255);
                }
                if(pos!=null&&StorageAssistant.container(client,pos))
                    StorageEdit.outline(out,matrix,new Box(pos).expand(.018),
                            CraftAutomation.validSupply(client,pos)?0x48FFD4:0xFF5757,255);
                BufferRenderer.drawWithGlobalProgram(out.end());
            } finally {
                RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.disableBlend();matrices.pop();
            }
        });
    }
}

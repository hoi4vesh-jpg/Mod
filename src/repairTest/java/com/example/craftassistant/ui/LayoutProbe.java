package com.example.craftassistant.ui;

import com.example.craftassistant.data.RecipeDefinition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.screen.Screen;

public final class LayoutProbe {
    private LayoutProbe(){}
    private static void press(Screen screen,String label){
        for(var child:screen.children())if(child instanceof net.minecraft.client.gui.widget.ButtonWidget b
                && b.getMessage().getString().contains(label)){b.onPress();return;}
        throw new IllegalStateException("Missing button "+label);
    }
    public static void wallControls(MinecraftClient client,net.minecraft.util.math.BlockPos depot){
        var screen=new BuildingScreen();
        client.setScreen(screen);
        press(screen,"▾");
        press(screen,"Отдельная");
        press(screen,"Сундуки");
        var hit=new net.minecraft.util.hit.BlockHitResult(net.minecraft.util.math.Vec3d.ofCenter(depot),
            net.minecraft.util.math.Direction.EAST,depot,false);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(
            client.player,client.world,net.minecraft.util.Hand.MAIN_HAND,hit);
        long window=client.getWindow().getHandle();
        if(!com.example.craftassistant.CraftAssistantClient.handleGlobalKey(window,257,0,1)||client.currentScreen!=screen)
            throw new IllegalStateException("Material editor return");
        var scope=com.example.craftassistant.storage.StorageConfig.scope(client);
        if(com.example.craftassistant.CraftAssistantClient.FARM.config().construction(scope).stream()
                .noneMatch(chest->chest.pos().equals(depot)))throw new IllegalStateException("Chest selection failed");
        var old=client.crosshairTarget;
        client.crosshairTarget=new net.minecraft.util.hit.BlockHitResult(client.player.getPos(),net.minecraft.util.math.Direction.UP,client.player.getBlockPos().down(),false);
        press(screen,"Двигать");
        client.crosshairTarget=old;
        var before=BuildingScreen.overlay(client);
        for(int key:new int[]{49,52,54,257})
            if(!com.example.craftassistant.CraftAssistantClient.handleGlobalKey(window,key,0,1))
                throw new IllegalStateException("Ignored key "+key);
        var after=BuildingScreen.overlay(client);
        if(client.currentScreen!=screen||after.width()!=before.width()-1||after.depth()!=2||after.height()!=before.height()+1)
            throw new IllegalStateException("Resize failed "+after.dimensions());
        press(screen,"Сброс");
        client.setScreen(null);
        System.out.println("WALL_CONTROLS_OK");
    }
    public static void verify(MinecraftClient client,RecipeDefinition recipe){
        for(int[] size:new int[][]{{320,240},{480,270},{640,360},{960,540}}){
            for(Screen page:new Screen[]{new CraftAssistantScreen(),new CraftAssistantScreen(true,false,0,0),
                    new CraftAssistantScreen(false,true,0,0),new CraftChestScreen(recipe,()->{})}){
                page.init(client,size[0],size[1]);
                var seen=new java.util.ArrayList<ClickableWidget>();
                for(var child:page.children())if(child instanceof ClickableWidget a && a.visible){
                    int x=a.getX(), y=a.getY(), right=x+a.getWidth(), bottom=y+a.getHeight();
                    if(x<0||y<0||right>size[0]||bottom>size[1])
                        throw new IllegalStateException("Offscreen "+a.getMessage().getString());
                    for(var b:seen)if(x<b.getX()+b.getWidth() && right>b.getX()
                            && y<b.getY()+b.getHeight() && bottom>b.getY())
                        throw new IllegalStateException("Overlap "+a.getMessage()+" with "+b.getMessage());
                    seen.add(a);
                }
            }
        }
        System.out.println("CRAFT_LAYOUT_OK 4 screens x 4 sizes");
    }
}

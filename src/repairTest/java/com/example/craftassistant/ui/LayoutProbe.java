package com.example.craftassistant.ui;

import com.example.craftassistant.data.RecipeDefinition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.screen.Screen;

public final class LayoutProbe {
    private LayoutProbe(){}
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

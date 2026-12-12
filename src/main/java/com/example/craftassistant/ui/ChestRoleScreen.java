package com.example.craftassistant.ui;

import com.example.craftassistant.storage.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public final class ChestRoleScreen extends Screen {
    private final BlockPos pos;
    private int page;
    public ChestRoleScreen(BlockPos pos){super(Text.literal("Сундук • "+pos.toShortString()));this.pos=pos;}
    private void pick(StorageConfig.Role role){StorageEdit.role(client,pos,role);close();}
    private void row(String name,int x,int y,int width,Runnable action){
        addDrawableChild(WarehouseButton.builder(Text.literal(name),b->action.run()).dimensions(x,y,width,19).build());
    }
    private void turn(int by){page+=by;clearChildren();init();}
    @Override protected void init(){
        int w=Math.min(368,width-10),x=(width-w)/2,third=w/3;
        row("Авто",x,26,third-2,()->pick(new StorageConfig.Role(null,false,true)));
        row("Грязнулька",x+third,26,third-2,()->pick(new StorageConfig.Role(null,true,false)));
        row("Не трогать",x+2*third,26,third,()->pick(new StorageConfig.Role(null,false,false)));
        var cats=StorageRules.Category.values();
        int perPage=2*Math.max(1,(height-78)/21);
        page=Math.floorMod(page,(cats.length+perPage-1)/perPage);
        for(int i=0;i<perPage&&i+page*perPage<cats.length;i++){
            var cat=cats[i+page*perPage];
            row(cat.label,x+i%2*(w/2),49+i/2*21,w/2-2,()->pick(new StorageConfig.Role(cat,false,false)));
        }
        row("<",x,height-25,35,()->turn(-1));
        row("Отмена",x+38,height-25,w-76,this::close);
        row(">",x+w-35,height-25,35,()->turn(1));
    }
    @Override public void render(DrawContext ctx,int x,int y,float delta){
        renderBackground(ctx);super.render(ctx,x,y,delta);
        ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,10,0xFF92DFFF);
    }
    @Override public boolean shouldPause(){return false;}
}

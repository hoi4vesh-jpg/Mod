package com.example.craftassistant.ui;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

public final class FarmProjectsScreen extends Screen {
    private final Screen parent;
    private final List<String> labels;
    private final List<String> details;
    private final IntConsumer approve;
    private int selected, cardWidth, left, top, rowHeight;

    public FarmProjectsScreen(Screen parent,List<String> labels,List<String> details,IntConsumer approve) {
        super(Text.literal("Проекты фермы"));
        this.parent=parent;
        this.labels=List.copyOf(labels);
        this.details=List.copyOf(details);
        this.approve=approve;
    }

    @Override protected void init(){
        cardWidth=Math.min(408,width-20);
        left=(width-cardWidth)/2;
        top=30;
        rowHeight=Math.max(18,Math.min(31,(height-66)/labels.size()));
        for(int i=0;i<labels.size();i++){
            int index=i;
            var label=(i==selected?"✓  ":"    ")+labels.get(i);
            button(textRenderer.trimToWidth(label,cardWidth-12),left,top+i*rowHeight,cardWidth,()->{
                selected=index;clearChildren();init();
            });
        }
        int half=(cardWidth-6)/2;
        button("Назад",left,height-27,half,this::close);
        button("Утвердить проект",left+half+6,height-27,half,()->approve.accept(selected));
    }

    private void button(String label,int x,int y,int w,Runnable action){
        addDrawableChild(WarehouseButton.builder(Text.literal(label),b->action.run())
                .dimensions(x,y,w,18).build());
    }

    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);
        ctx.fill(left-6,5,left+cardWidth+6,height-5,WarehouseButton.PANEL);
        ctx.fill(left-6,5,left+cardWidth+6,7,WarehouseButton.ACCENT);
        ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,13,0xFFE0F3DC);
        super.render(ctx,mouseX,mouseY,delta);
        if(rowHeight>=28)for(int i=0;i<details.size();i++){
            ctx.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(details.get(i),cardWidth-12),
                    left+6,top+i*rowHeight+19,i==selected?0xFFFFDC9A:0xFFA8BEB3);
        }else ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(details.get(selected),cardWidth-4),
                    width/2,height-39,0xFFFFDC9A);
    }

    @Override public void close(){client.setScreen(parent);}
    @Override public boolean shouldPause(){return false;}
}

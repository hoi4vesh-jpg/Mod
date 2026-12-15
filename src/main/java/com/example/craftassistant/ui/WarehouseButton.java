package com.example.craftassistant.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Shared controls for crafting, storage, fields and construction. */
public final class WarehouseButton extends ButtonWidget {
    static final int PANEL=0xF5101C2A, ACCENT=0xFF72DFCE;
    private static final Identifier FONT=new Identifier("minecraft","uniform");
    private String overflow;
    private WarehouseButton(int x,int y,int w,int h,Text message,PressAction action){
        super(x,y,w,h,message,action,DEFAULT_NARRATION_SUPPLIER);
    }
    public static Builder builder(Text message,PressAction action){return new Builder(message,action);}
    public static final class Builder extends ButtonWidget.Builder {
        private final Text label;
        private final PressAction action;
        private int x,y,w=150,h=20;
        private Builder(Text label,PressAction action){super(label,action);this.label=label;this.action=action;}
        @Override public Builder dimensions(int x,int y,int w,int h){
            this.x=x;this.y=y;this.w=w;this.h=h;return this;
        }
        @Override public ButtonWidget build(){return new WarehouseButton(x,y,w,h,label,action);}
    }
    private static Text caption(String label){
        return Text.literal(label).styled(style->style.withFont(FONT));
    }
    @Override public void renderButton(DrawContext ctx,int mouseX,int mouseY,float delta){
        String label=getMessage().getString();
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        boolean danger=label.contains("Стоп")||label.startsWith("Удалить")||label.startsWith("Сброс");
        boolean primary=label.contains("Старт")||label.startsWith("Продолжить")||label.startsWith("Готово")
                ||label.startsWith("Сохранить")||label.startsWith("Автосортировка")||label.startsWith("[+]");
        boolean over=active&&(isHovered()||isFocused());
        int edge=!active?0xFF334357:over?0xFFF0FAFF:danger?0xFFF197A1:primary?ACCENT:0xFF496482;
        int fill=!active?0xFF1E2A39:danger?(over?0xFF853747:0xFF5F2938):
                primary?(over?0xFF16665E:0xFF15524F):(over?0xFF345374:0xFF24384E);
        ctx.fill(x,y,x+w,y+h,edge);
        ctx.fill(x+1,y+1,x+w-1,y+h-1,fill);
        var font=MinecraftClient.getInstance().textRenderer;
        Text title=caption(label);
        boolean clipped=font.getWidth(title)>w-6;
        if(clipped){
            int end=label.length();
            while(end>0 && font.getWidth(caption(label.substring(0,end)+"…"))>w-6)end--;
            title=caption(label.substring(0,end)+"…");
        }
        String hint=clipped?label:null;
        if(!java.util.Objects.equals(hint,overflow)){
            overflow=hint;
            setTooltip(clipped?Tooltip.of(getMessage()):null);
        }
        ctx.drawCenteredTextWithShadow(font,title,x+w/2,y+(h-8)/2,active?0xFFF4FAFF:0xFFA9B9CD);
    }
}

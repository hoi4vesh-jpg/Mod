package com.example.craftassistant.ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
public final class WarehouseButton extends ButtonWidget{
 private WarehouseButton(int x,int y,int w,int h,Text message,PressAction action){super(x,y,w,h,message,action,DEFAULT_NARRATION_SUPPLIER);}
 public static Builder builder(Text message,PressAction action){return new Builder(message,action);}
 public static final class Builder extends ButtonWidget.Builder{
  private final Text label;private final PressAction action;private int x,y,w=150,h=20;
  public Builder(Text label,PressAction action){super(label,action);this.label=label;this.action=action;}
  @Override public Builder dimensions(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;return this;}
  @Override public ButtonWidget build(){return new WarehouseButton(x,y,w,h,label,action);}
 }
 @Override protected void renderButton(DrawContext ctx,int mouseX,int mouseY,float delta){
  String label=getMessage().getString();int x=getX(),y=getY(),w=getWidth(),h=getHeight();
  int base=label.contains("Стоп")?0xFF543039:label.contains("Автосортировка")||label.contains("Продолжить")?0xFF234A61:0xFF293747;
  if(!active)base=0xFF202833;else if(isHovered())base=label.contains("Стоп")?0xFF76434D:0xFF3B5269;
  ctx.fill(x+1,y,x+w-1,y+h,base);ctx.fill(x,y+1,x+w,y+h-1,base);
  ctx.fill(x+2,y+h-1,x+w-2,y+h,isHovered()?0xFF75C9ED:0xFF405367);
  if(isFocused())ctx.fill(x+2,y,x+w-2,y+1,0xFF75C9ED);
  var font=MinecraftClient.getInstance().textRenderer;
  ctx.drawCenteredTextWithShadow(font,getMessage(),x+w/2,y+(h-8)/2,active?0xFFE2F2FF:0xFF7F90A0);
 }
}
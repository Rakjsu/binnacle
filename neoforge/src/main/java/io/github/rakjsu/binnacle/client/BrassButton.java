package io.github.rakjsu.binnacle.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Brass button. */
final class BrassButton extends AbstractButton {
    private final Consumer<BrassButton> press;

    BrassButton(int x, int y, int w, int h, Component text, Consumer<BrassButton> press) {
        super(x, y, w, h, text);
        this.press = press;
    }

    @Override public void onPress() { press.accept(this); }

    @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float part) {
        Art.Pieces p = new Art.Pieces(g);
        Art.box(p, !active ? Art.Box.BUTTON_OFF : isHoveredOrFocused() ? Art.Box.BUTTON_LIT : Art.Box.BUTTON, getX(), getY(), width, height);
        p.draw();
        var font = Minecraft.getInstance().font;
        g.drawString(font, getMessage(), getX() + (width - font.width(getMessage()) + 1) / 2, getY() + (height - 7) / 2, active ? 0xff2c1c0c : 0xff48402f, false);
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}

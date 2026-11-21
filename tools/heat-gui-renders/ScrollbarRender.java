import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The shipped scrollbar on both panel doors, at its scroll positions and in a constructor page. */
final class ScrollbarRender {
    private ScrollbarRender() {
    }

    static void sheets(Path out) throws Exception {
        var states = new GuiPrototypes.Prototype("scrollbar-states", 176, 214, (door, skin) -> {
            door.title("Scrollbars");
            skin.group(door.c, new Rect(10, 37, door.w - 20, 150), List.of("Travel"));
            String[] labels = {"Long", "Mid", "End", "Drag"};
            for (int index = 0; index < labels.length; index++) {
                int x = 21 + index * 40;
                skin.text(door.c, labels[index], x + 4 - door.m.width(labels[index]) / 2, 55, Palette.MUTED);
                var track = new Rect(x, 72, 8, 100);
                int height = index == 0 ? 92 : 30;
                int offset = 35;
                if (index == 0) offset = 0;
                else if (index == 2) offset = track.h() - height;
                var thumb = new Rect(x, track.y() + offset, 8, height);
                skin.scrollbar(door.c, track, thumb, index == 3);
            }
            skin.text(door.c, "Metal thumb", 12, 194, Palette.MUTED);
        });
        paired(out, states);
        for (var page : GuiPrototypes.constructor()) {
            if (page.file().equals("equipment-constructor-nozzles")) {
                paired(out, page);
                var narrow = new GuiPrototypes.Prototype("scrollbar-constructor-narrow", 320, 240, page.body(), true);
                paired(out, narrow);
            }
        }
    }

    private static void paired(Path out, GuiPrototypes.Prototype page) throws Exception {
        var titles = new ArrayList<>(List.of("Light panel", "Dark panel"));
        var images = new ArrayList<>(List.of(GuiPrototypes.render(page, PanelSkin.LIGHT, false),
                GuiPrototypes.render(page, PanelSkin.DARK, false)));
        if (page.scrolls()) {
            titles.addAll(List.of("Light, scrolled to the end", "Dark, scrolled to the end"));
            images.addAll(List.of(GuiPrototypes.render(page, PanelSkin.LIGHT, true),
                    GuiPrototypes.render(page, PanelSkin.DARK, true)));
        }
        Path file = out.resolve(page.file() + ".png");
        HeatDiagramRender.grid(file, titles, images);
        System.out.println(file.toAbsolutePath());
    }
}

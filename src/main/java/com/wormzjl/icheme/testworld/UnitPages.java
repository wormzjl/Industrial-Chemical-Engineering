package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.control.ControlFacts;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The pages of the refinery's units ({@link UnitPage}). Each reads as its unit's process flow diagram: the make-up gas along the top, the recycle gas under it from its compressor back to the reactors, the feed, the
 * heaters and the reactors on one line, the separators under them, the columns at the right with their products beside them. A piece stands by the height of its main line ({@link Page#on}), so the line from one
 * to the next runs straight.
 */
public final class UnitPages {
    private UnitPages() {}

    /** The page of the unit {@code unit}, by its name. */
    public static UnitPage of(String unit) {
        return switch (unit) {
            case "U-300" -> diesel();
            case "U-400" -> residue();
            case "U-500" -> cracker();
            case "U-600" -> treating();
            case "U-700" -> sourWater();
            case "U-800" -> hydrogen();
            default -> throw new IllegalArgumentException(unit);
        };
    }

    static UnitPage diesel() {
        var p = new Page();
        // The make-up hydrogen's two stages and their spillback.
        p.end("MAKE-UP HYDROGEN", 40, 40).tee("MAKE-UP SPILLBACK", 120, 40).on("K-302", 145, 40).on("A-302", 210, 40).on("K-303", 300, 40).on("A-303", 365, 40);
        p.tee("MAKE-UP SPILLBACK off", 455, 40).valve("MAKE-UP SPILLBACK", 290, 95).valve("MAKE-UP HYDROGEN", 510, 40);
        // The recycle gas, from the absorber's top to the reactor.
        p.tee("HYDROGEN PURGE", 978, 70).valve("HYDROGEN PURGE", 1035, 70).end("HYDROGEN PURGE", 1120, 70).on("K-301", 790, 112);
        p.tee("make-up 4", 730, 150).tee("quench", 600, 150).on("E-302", 440, 205);
        // The feed, the heater and the reactor.
        p.end("DIESEL FEED", 110, 350).on("P-301", 180, 350).on("E-301", 310, 350).on("H-301", 460, 350).end("FUEL GAS", 489, 446).top("R-301", 650, 235);
        // The effluent: the wash, the cooler and the two separators.
        p.end("WASH WATER", 290, 665).on("P-302", 380, 665).tee("wash", 480, 665).on("A-301", 520, 665).on("D-301", 720, 665);
        p.tee("LOOP RELIEF", 752, 540).valve("LOOP RELIEF", 600, 540).end("LOOP RELIEF", 515, 540);
        p.valve("SOUR WATER", 800, 730).end("SOUR WATER", 868, 730);
        p.valve("V-301", 925, 665).on("D-302", 990, 665).valve("FLASH GAS", 1095, 625).end("FLASH GAS", 1170, 625).on("E-303", 1125, 665);
        // The recycle gas absorber and the stripper.
        p.top("T-302", 840, 263).end("LEAN SOLVENT", 775, 318).end("RICH SOLVENT", 934, 603);
        p.top("T-301", 1260, 250).ends("T-301", 1180, 1260, 250).end("steam", 1220, 549).end("bottoms", 1354, 614).end("offgas", 1437, 222).end("distillate", 1510, 327).end("water", 1500, 306);
        return p.done();
    }

    static UnitPage residue() {
        var p = new Page();
        p.end("MAKE-UP HYDROGEN", 40, 40).tee("MAKE-UP SPILLBACK", 120, 40).on("K-402", 145, 40).on("A-403", 210, 40).on("K-403", 300, 40).on("A-404", 365, 40).on("K-404", 455, 40).on("A-405", 520, 40);
        p.tee("MAKE-UP SPILLBACK off", 610, 40).valve("MAKE-UP SPILLBACK", 370, 95).valve("MAKE-UP HYDROGEN", 665, 40);
        p.tee("HYDROGEN PURGE", 1038, 70).valve("HYDROGEN PURGE", 1085, 20).end("HYDROGEN PURGE", 1170, 20).on("K-401", 920, 112);
        p.tee("make-up 6", 885, 150).tee("hydrogen 3", 845, 150).valve("hydrogen 3", 815, 205).tee("quench 2", 710, 150).tee("quench 1", 560, 150).on("E-402", 400, 205);
        p.end("RESIDUE FEED", 40, 350).on("P-401", 105, 350).on("E-401", 220, 350).on("H-401", 420, 350).end("FUEL GAS", 449, 446).top("R-401", 600, 235).top("R-402", 745, 235);
        p.tee("effluent bypass off", 350, 425).valve("effluent bypass", 272, 425).tee("effluent bypass", 190, 425);
        // The cold side: the wash, the cooler, the cold separator and its flash drum.
        p.end("WASH WATER", 40, 605).on("P-404", 125, 605).tee("wash", 212, 605).on("A-401", 260, 605).on("D-402", 400, 605);
        p.tee("LOOP RELIEF", 432, 530).valve("LOOP RELIEF", 340, 530).end("LOOP RELIEF", 255, 530).valve("SOUR WATER", 510, 660).end("SOUR WATER", 590, 660);
        p.valve("V-402", 590, 605).top("D-404", 660, 575).valve("FLASH GAS", 735, 560).end("FLASH GAS", 805, 560).valve("V-405", 745, 605).tee("cold oil 3", 820, 650);
        // The hot side: the hot separator and its flash drum.
        p.on("D-401", 180, 755).valve("V-401", 320, 755).on("D-403", 400, 755).valve("V-404", 578, 715).valve("V-403", 540, 755).tee("hot flash gas 2", 640, 755);
        p.top("T-401", 900, 253).end("LEAN SOLVENT", 845, 308).end("RICH SOLVENT", 994, 593);
        // The two columns, the lower one behind its surge drum and its heater.
        p.top("T-402", 1250, 97).ends("T-402", 1170, 1250, 97).end("STRIPPER STEAM", 1180, 396).end("OFF GAS", 1490, 65).end("NAPHTHA", 1495, 174).end("OVERHEAD WATER", 1515, 153);
        p.tee("SURGE DRUM GAS", 1427, 65).valve("SURGE DRUM GAS", 1010, 690);
        p.on("D-405", 820, 750).on("P-402", 910, 750).on("H-402", 1065, 750).valve("XV-402", 1020, 850).end("COLUMN FUEL GAS", 930, 850);
        p.top("T-403", 1250, 480).ends("T-403", 1170, 1250, 480).end("COLUMN STEAM", 1185, 779).end("FUEL OIL", 1344, 842).end("COLUMN GAS", 1427, 454).end("DISTILLATE", 1500, 557).end("COLUMN WATER", 1510, 536);
        return p.done();
    }

    static UnitPage cracker() {
        var p = new Page();
        p.end("MAKE-UP HYDROGEN", 40, 40).tee("MAKE-UP SPILLBACK", 120, 40).on("K-503", 145, 40).on("A-503", 210, 40).on("K-504", 300, 40).on("A-504", 365, 40).on("K-505", 455, 40).on("A-505", 520, 40);
        p.tee("MAKE-UP SPILLBACK off", 610, 40).valve("MAKE-UP SPILLBACK", 370, 95).valve("MAKE-UP HYDROGEN", 665, 40);
        p.tee("HYDROGEN PURGE", 1178, 70).valve("HYDROGEN PURGE", 1230, 70).end("HYDROGEN PURGE", 1315, 70).tee("make-up 6", 1000, 70).on("K-501", 1030, 112);
        p.tee("hydrogen 1", 975, 170).tee("quench 1", 940, 170).tee("quench 2", 845, 170).valve("V-502", 660, 220).on("E-502", 705, 220);
        p.valve("HYDROGEN TO R-501", 335, 220).on("E-504", 380, 220);
        // The two reactors, each behind its heater.
        p.end("GAS OIL FEED", 40, 365).on("P-501", 100, 365).on("E-501", 210, 365).on("H-501", 390, 365).end("FUEL GAS 1", 419, 461).top("R-501", 540, 250);
        p.tee("treated bypass 1 off", 564, 520).valve("EFFLUENT TO E-501", 340, 520).tee("treated bypass 1", 564, 550);
        p.on("H-502", 735, 365).valve("XV-502", 700, 470).end("FUEL GAS 2", 632, 470).top("R-502", 885, 250);
        p.on("P-502", 600, 630).valve("OIL TO R-502", 675, 630).tee("UNCONVERTED OIL", 1414, 670).valve("UNCONVERTED OIL", 1470, 670).end("UNCONVERTED OIL", 1565, 670);
        // The effluent of both.
        p.end("WASH WATER", 40, 760).on("P-503", 130, 760).tee("wash", 205, 760).tee("cracked 3", 205, 835).on("A-501", 245, 760).on("D-501", 385, 760);
        p.tee("LOOP RELIEF", 417, 590).valve("LOOP RELIEF", 310, 590).end("LOOP RELIEF", 225, 590).valve("SOUR WATER", 490, 825).end("SOUR WATER", 570, 825);
        p.valve("V-501", 550, 760).on("D-504", 615, 760).valve("FLASH GAS", 710, 715).end("FLASH GAS", 785, 715).valve("XV-504", 745, 760).on("E-506", 820, 760);
        p.on("H-503", 960, 760).valve("XV-503", 920, 865).end("FUEL GAS 3", 845, 865);
        p.top("T-502", 1040, 313).end("LEAN SOLVENT", 985, 368).end("RICH SOLVENT", 1134, 645);
        p.top("T-501", 1320, 240).ends("T-501", 1240, 1320, 240).end("steam", 1275, 539).end("OFF GAS", 1497, 210).end("COLUMN WATER", 1575, 296).end("NAPHTHA", 1560, 317).end("JET FUEL", 1560, 389).end("DIESEL", 1555, 447);
        return p.done();
    }

    static UnitPage treating() {
        var p = new Page();
        p.end("RICH SOLVENT FROM U-300", 80, 200).end("RICH SOLVENT FROM U-400", 80, 250).end("RICH SOLVENT FROM U-500", 80, 300);
        p.tee("RICH SOLVENT FROM U-400", 180, 250).tee("RICH SOLVENT FROM U-500", 215, 250);
        p.on("D-601", 260, 250).tee("FLASH DRUM NITROGEN", 292, 170).end("FLASH DRUM NITROGEN", 180, 170).valve("FLASH GAS", 360, 170).end("FLASH GAS", 440, 170).valve("SKIMMED OIL", 380, 250).end("SKIMMED OIL", 465, 250);
        p.on("E-601", 370, 340).top("T-601", 640, 120).ends("T-601", 560, 640, 120).end("ACID GAS", 817, 80);
        p.end("REBOILER STEAM", 550, 452).valve("REBOILER CONDENSATE", 590, 500).end("REBOILER CONDENSATE", 495, 500);
        p.on("A-601", 540, 600).tee("WATER MAKE-UP", 670, 600).valve("WATER MAKE-UP", 620, 660).end("WATER MAKE-UP", 530, 660);
        p.tee("SOLUTION MAKE-UP", 790, 600).valve("SOLUTION MAKE-UP", 850, 660).end("SOLUTION MAKE-UP", 950, 660).tee("spillback P-603", 890, 250);
        p.on("D-602", 930, 250).tee("NITROGEN", 962, 170).end("NITROGEN", 890, 170).valve("NITROGEN VENT", 1030, 170).end("NITROGEN VENT", 1115, 170);
        p.tee("suction P-604", 1040, 250).tee("suction P-602", 1040, 370).on("P-604", 1080, 250).on("P-603", 1080, 370).on("P-602", 1080, 490);
        p.tee("spillback P-604 off", 1170, 250).tee("spillback P-603 off", 1170, 370).tee("spillback P-602 off", 1170, 490);
        p.end("LEAN SOLVENT TO U-500", 1290, 250).end("LEAN SOLVENT TO U-400", 1290, 370).end("LEAN SOLVENT TO U-300", 1290, 490);
        p.valve("spillback P-604", 1100, 310).valve("spillback P-603", 1100, 430).valve("spillback P-602", 1100, 550).tee("spillback P-604", 990, 310).tee("spillback P-602", 990, 430);
        return p.done();
    }

    static UnitPage sourWater() {
        var p = new Page();
        p.end("SOUR WATER FROM U-400", 80, 130).end("OVERHEAD WATER FROM U-400", 90, 180).end("SOUR WATER FROM U-500", 80, 230).end("SOUR WATER FROM U-300", 80, 280).end("STORED SOUR WATER", 80, 340);
        p.tee("OVERHEAD WATER FROM U-400", 200, 180).tee("SOUR WATER FROM U-400", 200, 230).tee("SOUR WATER FROM U-300", 200, 280).valve("STORED SOUR WATER", 165, 340).tee("STORED SOUR WATER", 230, 280);
        p.on("D-701", 270, 280).tee("NITROGEN", 302, 200).end("NITROGEN", 302, 160).valve("DRUM GAS", 370, 200).end("DRUM GAS", 450, 200);
        p.on("P-701", 370, 280).on("E-701", 420, 280).top("T-701", 660, 169).ends("T-701", 580, 660, 169).end("SOUR GAS", 837, 130);
        p.end("REBOILER STEAM", 590, 501).valve("REBOILER CONDENSATE", 630, 550).end("REBOILER CONDENSATE", 545, 550);
        p.on("A-701", 540, 620).tee("SOFT WATER MAKE-UP", 700, 620).valve("SOFT WATER MAKE-UP", 640, 680).end("SOFT WATER MAKE-UP", 540, 680).tee("wash spillback", 890, 340);
        p.on("D-702", 930, 340).tee("WASH DRUM NITROGEN", 962, 250).end("WASH DRUM NITROGEN", 962, 205).valve("NITROGEN VENT", 1030, 250).end("NITROGEN VENT", 1115, 250);
        p.tee("STRIPPED WATER", 1040, 340).valve("STRIPPED WATER", 1100, 480).end("STRIPPED WATER", 1190, 480).on("P-702", 1080, 340).tee("wash spillback off", 1160, 340).valve("wash spillback", 1090, 410);
        p.tee("WASH WATER TO U-300", 1210, 340).tee("WASH WATER TO U-400", 1210, 390).end("WASH WATER TO U-300", 1320, 340).end("WASH WATER TO U-400", 1320, 390).end("WASH WATER TO U-500", 1320, 440);
        return p.done();
    }

    static UnitPage hydrogen() {
        var p = new Page();
        p.end("RAW HYDROGEN", 70, 200).valve("RAW HYDROGEN", 180, 200).tee("LOOP PURGES", 420, 200).top("X-801", 520, 185);
        p.end("PURGE FROM U-300", 70, 280).end("PURGE FROM U-400", 70, 330).end("PURGE FROM U-500", 70, 380).tee("PURGE FROM U-400", 180, 330).tee("PURGE FROM U-500", 230, 330);
        p.tee("PURGE RELIEF", 420, 330).valve("PURGE RELIEF", 480, 380).end("PURGE RELIEF", 570, 380);
        p.end("TAIL GAS", 533, 120).tee("HYDROGEN IMPORT", 640, 230).end("HYDROGEN IMPORT", 640, 300);
        p.tee("HYDROGEN TO U-500", 720, 230).tee("HYDROGEN TO U-400", 760, 230).end("HYDROGEN TO U-300", 860, 180).end("HYDROGEN TO U-400", 860, 230).end("HYDROGEN TO U-500", 860, 280);
        return p.done();
    }

    /** A page while its pieces are set out. */
    private static final class Page {
        private final Map<String, ControlFacts.Place> places = new LinkedHashMap<>();

        /** Equipment {@code tag}, its left edge at {@code x} and its main line at {@code line}: a pump's suction, a compressor's, an exchanger's tubes, a cooler's, a heater's convection inlet, a lying drum's inlet. */
        Page on(String tag, int x, int line) {
            return top(tag, x, line - switch (tag.charAt(0)) {
                case 'P' -> 13;
                case 'K' -> 19;
                case 'E', 'D' -> 14;
                case 'A' -> 8;
                case 'H' -> 20;
                default -> throw new IllegalArgumentException(tag);
            });
        }

        /** Equipment {@code tag} by its top left corner. */
        Page top(String tag, int x, int y) {
            return put(tag, x, y);
        }

        /** A valve by its middle. */
        Page valve(String name, int x, int y) {
            return put(UnitPage.valve(name), x - 12, y - 12);
        }

        /** A tee by its point. */
        Page tee(String line, int x, int y) {
            return put(UnitPage.tee(line), x - 11, y - 13);
        }

        /** The open end of a stream by the middle of its name. */
        Page end(String stream, int x, int y) {
            return put(UnitPage.end(stream), x, y);
        }

        /** The cooling water's two ends beside the column {@code column}, whose corner is at {@code left}, {@code top}: their names one under the other at {@code x}. */
        Page ends(String column, int x, int left, int top) {
            return end(UnitPage.water(column, true), x, top + 8).end(UnitPage.water(column, false), x, top + 28);
        }

        private Page put(String name, int x, int y) {
            if (places.put(name, new ControlFacts.Place(x, y)) != null) throw new IllegalArgumentException("Two places for " + name);
            return this;
        }

        UnitPage done() {
            return new UnitPage(places);
        }
    }
}

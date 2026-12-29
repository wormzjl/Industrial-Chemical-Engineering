package com.wormzjl.icheme.science.aqueous;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The one water chemistry (batch 2026-12-25-amine-absorption, A1) against its reference script
 * {@code tools/amine-absorption/aqueous-law.mjs} and the states of the two laws it took the place of, one amine's and sour water's.
 */
final class AqueousLawTest {
    /** Every master, in the order of the totals below; the bound compounds are listed too, as an island's list has them. */
    private static final List<String> COMPOUNDS = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine", "Ammonia", "CarbonDioxide",
            "HydrogenSulfide", "HydrogenChloride", "MonoethanolamineCarbonDioxide", "MonoethanolamineHydrogenSulfide", "Water");
    private static final int MEA = 0, DEA = 1, MDEA = 2, NH3 = 3, CO2 = 4, H2S = 5, HCL = 6, MASTERS = 7;
    private static final AqueousPlan PLAN = AqueousPlan.of(AqueousPlanTest.RECORDS, COMPOUNDS, AqueousPlanTest.TAGS);

    private static AqueousState solve(AqueousPlan plan, double kelvin, double[] totals, double[] capacities, double anion, double cation) {
        var state = new AqueousState();
        AqueousLaw.solve(plan, kelvin, totals, capacities, anion, cation, state);
        return state;
    }

    private static double[] totals(double mea, double dea, double mdea, double ammonia, double carbon, double sulfide) {
        return new double[] {mea, dea, mdea, ammonia, carbon, sulfide, 0};
    }

    private static double held(AqueousState state, String species) { return state.molality(PLAN.speciesOf(species)); }

    private static double apart(double expected, double actual) {
        return expected == actual ? 0 : Math.abs(actual - expected) / Math.abs(expected);
    }

    private static void near(double expected, double actual, double relative, String what) {
        assertTrue(apart(expected, actual) <= relative, () -> what + ": expected " + expected + ", got " + actual);
    }

    // ---- 1. One amine alone.

    /**
     * °C, the amine (0 MEA, 1 DEA, 2 MDEA), mol/kg of it, of carbon dioxide, of hydrogen sulfide and of a strong anion; then the two pressures (Pa), the pH and the ionic strength
     * of the law of one amine that this one took the place of (Deshmukh and Mather's, {@code tools/amine-absorption/dm-law.mjs}), printed before it left:
     * 30 % MEA and DEA, 50 and 23.4 % MDEA at nine loadings; six solutions above the cap of their pair terms; and an anion up to twice the amine,
     * where the free charge is a small difference of the two. Those with the anion are {@code aqueous-law.mjs}'s, in which it takes its share of the water's activity.
     */
    private static final double[][] ONE_AMINE = {
            {40.0, 0, 7.016559079427449, 0.0701655907942745, 0.0, 0.0, 0.01330154226605111, 0.0, 11.192579966908704, 0.08575199442523436},
            {40.0, 0, 7.016559079427449, 0.7016559079427449, 0.0, 0.0, 1.3154415886212165, 0.0, 10.23390611843426, 0.728752509955229},
            {40.0, 0, 7.016559079427449, 2.1049677238282345, 0.0, 0.0, 43.45833124620402, 0.0, 9.479390289567057, 2.143581645314369},
            {40.0, 0, 7.016559079427449, 3.5082795397137243, 0.0, 0.0, 8442.532843332263, 0.0, 8.317767135494579, 3.5470889392042935},
            {40.0, 0, 7.016559079427449, 5.613247263541959, 0.0, 0.0, 2254772.926671437, 0.0, 6.897598094025008, 5.104842472017673},
            {40.0, 0, 7.016559079427449, 0.0, 0.0701655907942745, 0.0, 0.0, 2.335516119167906, 11.217652471722591, 0.07565264274863226},
            {40.0, 0, 7.016559079427449, 0.0, 2.1049677238282345, 0.0, 0.0, 1930.7085898405055, 9.657991474344984, 2.1037629642547735},
            {40.0, 0, 7.016559079427449, 0.0, 5.613247263541959, 0.0, 0.0, 75256.92413139665, 8.565840725867943, 5.55728518839909},
            {40.0, 0, 7.016559079427449, 1.7541397698568622, 1.7541397698568622, 0.0, 179.05980595408195, 8226.299213284388, 8.998606618341878, 3.5215709132573343},
            {120.0, 0, 7.016559079427449, 0.0701655907942745, 0.0, 0.0, 24.878141617466948, 0.0, 9.52893220302074, 0.07722394408957392},
            {120.0, 0, 7.016559079427449, 0.7016559079427449, 0.0, 0.0, 2225.321157592271, 0.0, 8.570405614009202, 0.7091239604381219},
            {120.0, 0, 7.016559079427449, 2.1049677238282345, 0.0, 0.0, 60483.52880429647, 0.0, 7.845409689991314, 2.1097419713514114},
            {120.0, 0, 7.016559079427449, 3.5082795397137243, 0.0, 0.0, 1195293.3098276057, 0.0, 7.158576307735693, 3.4090113099108708},
            {120.0, 0, 7.016559079427449, 5.613247263541959, 0.0, 0.0, 1.3324712491141902E7, 0.0, 6.544661867478788, 4.403867783970087},
            {120.0, 0, 7.016559079427449, 0.0, 0.0701655907942745, 0.0, 0.0, 147.85543513179107, 9.537026673787553, 0.07462560690639872},
            {120.0, 0, 7.016559079427449, 0.0, 2.1049677238282345, 0.0, 0.0, 104604.2466607369, 8.004619191276747, 2.0697602116618654},
            {120.0, 0, 7.016559079427449, 0.0, 5.613247263541959, 0.0, 0.0, 2037346.8710743608, 7.1431734676607705, 4.923304655412289},
            {120.0, 0, 7.016559079427449, 1.7541397698568622, 1.7541397698568622, 0.0, 181305.57920220285, 340047.3472250637, 7.431820940571102, 3.3817586789799057},
            {40.0, 1, 4.076197722764206, 0.04076197722764206, 0.0, 0.0, 0.4669937659619412, 0.0, 10.525247074202838, 0.05746312594349775},
            {40.0, 1, 4.076197722764206, 0.40761977227642066, 0.0, 0.0, 51.53758049578316, 0.0, 9.566718473066151, 0.44987331707836486},
            {40.0, 1, 4.076197722764206, 1.2228593168292619, 0.0, 0.0, 1297.3494972897897, 0.0, 8.863191384375769, 1.2823748985234054},
            {40.0, 1, 4.076197722764206, 2.038098861382103, 0.0, 0.0, 20898.714589118037, 0.0, 8.2135828674278, 2.0892202128876574},
            {40.0, 1, 4.076197722764206, 3.2609581782113652, 0.0, 0.0, 636981.3158093528, 0.0, 7.273588026450513, 3.1372833192120804},
            {40.0, 1, 4.076197722764206, 0.0, 0.04076197722764206, 0.0, 0.0, 6.580237953475033, 10.591681294978738, 0.042047327801279975},
            {40.0, 1, 4.076197722764206, 0.0, 1.2228593168292619, 0.0, 0.0, 5220.345729962094, 9.030585340985581, 1.2190294477671426},
            {40.0, 1, 4.076197722764206, 0.0, 3.2609581782113652, 0.0, 0.0, 133536.4994299011, 8.057369305542286, 3.161628906356843},
            {40.0, 1, 4.076197722764206, 1.0190494306910516, 1.0190494306910516, 0.0, 3847.0226011867844, 16720.28163235047, 8.457130631601336, 2.0559678500722276},
            {100.0, 1, 4.076197722764206, 0.04076197722764206, 0.0, 0.0, 34.621866286312546, 0.0, 9.38561649370708, 0.04501538155860662},
            {100.0, 1, 4.076197722764206, 0.40761977227642066, 0.0, 0.0, 3369.0748556272843, 0.0, 8.404479864299718, 0.41395878811276166},
            {100.0, 1, 4.076197722764206, 1.2228593168292619, 0.0, 0.0, 73196.51266831, 0.0, 7.717003558205628, 1.2243741965532573},
            {100.0, 1, 4.076197722764206, 2.038098861382103, 0.0, 0.0, 710595.5528668691, 0.0, 7.174787827719847, 1.973436828618703},
            {100.0, 1, 4.076197722764206, 3.2609581782113652, 0.0, 0.0, 5667806.16458813, 0.0, 6.622490738299149, 2.683643024505461},
            {100.0, 1, 4.076197722764206, 0.0, 0.04076197722764206, 0.0, 0.0, 119.3720903088768, 9.399655300168053, 0.042373385920631584},
            {100.0, 1, 4.076197722764206, 0.0, 1.2228593168292619, 0.0, 0.0, 82610.9396764517, 7.867123592003857, 1.1928731923052418},
            {100.0, 1, 4.076197722764206, 0.0, 3.2609581782113652, 0.0, 0.0, 1210586.4710789586, 7.082294461257803, 2.8204281577387396},
            {100.0, 1, 4.076197722764206, 1.0190494306910516, 1.0190494306910516, 0.0, 175518.9586354983, 215813.67409564715, 7.356701301075329, 1.9462750737649557},
            {40.0, 2, 8.392077878482713, 0.08392077878482714, 0.0, 0.0, 109.12472413030576, 0.0, 9.738438856120078, 0.08882313419751815},
            {40.0, 2, 8.392077878482713, 0.8392077878482713, 0.0, 0.0, 5280.13672850207, 0.0, 8.897645904448705, 0.8520862991529407},
            {40.0, 2, 8.392077878482713, 2.5176233635448138, 0.0, 0.0, 20519.262954037233, 0.0, 8.603988475046371, 2.5506372673162248},
            {40.0, 2, 8.392077878482713, 4.196038939241356, 0.0, 0.0, 29922.985850630645, 0.0, 8.508859325282979, 4.264229539387357},
            {40.0, 2, 8.392077878482713, 6.713662302786171, 0.0, 0.0, 47155.13105808529, 0.0, 8.300417533170119, 6.829878337795022},
            {40.0, 2, 8.392077878482713, 0.0, 0.08392077878482714, 0.0, 0.0, 29.56911516017758, 9.740240762923076, 0.08407954548348719},
            {40.0, 2, 8.392077878482713, 0.0, 2.5176233635448138, 0.0, 0.0, 14525.469888762826, 8.357044159191377, 2.505318375781604},
            {40.0, 2, 8.392077878482713, 0.0, 6.713662302786171, 0.0, 0.0, 177513.37479797623, 7.69259603730541, 6.527937677228076},
            {40.0, 2, 8.392077878482713, 2.098019469620678, 2.098019469620678, 0.0, 24292.937315921492, 13529.184955268043, 8.303178860128076, 4.202630199899097},
            {100.0, 2, 8.392077878482713, 0.08392077878482714, 0.0, 0.0, 3911.800302624382, 0.0, 8.65745228080215, 0.08437534897396051},
            {100.0, 2, 8.392077878482713, 0.8392077878482713, 0.0, 0.0, 176681.35315364526, 0.0, 7.821598639299108, 0.8247066329961078},
            {100.0, 2, 8.392077878482713, 2.5176233635448138, 0.0, 0.0, 685646.3093693617, 0.0, 7.525967185304687, 2.4716738983202067},
            {100.0, 2, 8.392077878482713, 4.196038939241356, 0.0, 0.0, 1007286.5171300541, 0.0, 7.430333664441391, 4.145941074083445},
            {100.0, 2, 8.392077878482713, 6.713662302786171, 0.0, 0.0, 1540991.1472222754, 0.0, 7.23708496822227, 6.665053164553471},
            {100.0, 2, 8.392077878482713, 0.0, 0.08392077878482714, 0.0, 0.0, 421.46782848520485, 8.649200787249157, 0.08406176529350479},
            {100.0, 2, 8.392077878482713, 0.0, 2.5176233635448138, 0.0, 0.0, 181699.52438230265, 7.289567933063328, 2.4425207723953335},
            {100.0, 2, 8.392077878482713, 0.0, 6.713662302786171, 0.0, 0.0, 1527072.2553640169, 6.7491663145939915, 5.955102754988125},
            {100.0, 2, 8.392077878482713, 2.098019469620678, 2.098019469620678, 0.0, 796045.6833459997, 167460.4808477836, 7.234301613440578, 4.076340154826573},
            {40.0, 2, 2.56363736757827, 0.0256363736757827, 0.0, 0.0, 12.553543868149042, 0.0, 10.022442629102223, 0.04103560948356665},
            {40.0, 2, 2.56363736757827, 0.25636373675782703, 0.0, 0.0, 937.4534476562857, 0.0, 9.158877387028317, 0.30047832395911156},
            {40.0, 2, 2.56363736757827, 0.7690912102734809, 0.0, 0.0, 6853.13792467458, 0.0, 8.700561873275044, 0.8359583311727221},
            {40.0, 2, 2.56363736757827, 1.281818683789135, 0.0, 0.0, 18719.754340413896, 0.0, 8.429565183994171, 1.353856737078541},
            {40.0, 2, 2.56363736757827, 2.0509098940626163, 0.0, 0.0, 74186.56514321762, 0.0, 7.964273209513228, 2.090472203555917},
            {40.0, 2, 2.56363736757827, 0.0, 0.0256363736757827, 0.0, 0.0, 10.244859822938945, 10.1176767701739, 0.0260568470392166},
            {40.0, 2, 2.56363736757827, 0.0, 0.7690912102734809, 0.0, 0.0, 6243.064861460959, 8.646255937228231, 0.7642791183845911},
            {40.0, 2, 2.56363736757827, 0.0, 2.0509098940626163, 0.0, 0.0, 92265.64168800361, 7.845533987463641, 1.9748180332611867},
            {40.0, 2, 2.56363736757827, 0.6409093418945675, 0.6409093418945675, 0.0, 10626.391040159611, 8983.289245933396, 8.37976456761855, 1.3060222011544926},
            {100.0, 2, 2.56363736757827, 0.0256363736757827, 0.0, 0.0, 529.4186072030185, 0.0, 9.004824529794954, 0.028690766865014948},
            {100.0, 2, 2.56363736757827, 0.25636373675782703, 0.0, 0.0, 33197.13121167303, 0.0, 8.103921244631737, 0.25890324955343386},
            {100.0, 2, 2.56363736757827, 0.7690912102734809, 0.0, 0.0, 227329.3353518108, 0.0, 7.645096024099065, 0.7567092133285459},
            {100.0, 2, 2.56363736757827, 1.281818683789135, 0.0, 0.0, 590005.8654336851, 0.0, 7.384581158791778, 1.2402351809258971},
            {100.0, 2, 2.56363736757827, 2.0509098940626163, 0.0, 0.0, 1864462.5599179273, 0.0, 7.002106845398044, 1.9106467391486213},
            {100.0, 2, 2.56363736757827, 0.0, 0.0256363736757827, 0.0, 0.0, 150.42507013001372, 9.019368744128238, 0.026259329922822157},
            {100.0, 2, 2.56363736757827, 0.0, 0.7690912102734809, 0.0, 0.0, 78737.16687176733, 7.581276620551697, 0.7393472834757712},
            {100.0, 2, 2.56363736757827, 0.0, 2.0509098940626163, 0.0, 0.0, 734157.0290024134, 6.9407090305414, 1.7580474790345788},
            {100.0, 2, 2.56363736757827, 0.6409093418945675, 0.6409093418945675, 0.0, 329482.2279893302, 104858.10456469722, 7.337337583225794, 1.2167414107309273},
            {40.0, 0, 12.0, 4.0, 0.0, 0.0, 68.31885609921692, 0.0, 9.383588381123845, 4.0431527446103015},
            {120.0, 0, 12.0, 4.0, 0.0, 0.0, 97586.1930939978, 0.0, 7.7491146647661076, 4.003132744066097},
            {40.0, 0, 20.0, 6.0, 3.0, 0.0, 162.1011571728446, 10198.606668869204, 9.091804414566457, 9.0200107176779},
            {120.0, 0, 20.0, 6.0, 3.0, 0.0, 215329.81786262785, 467987.1141699233, 7.480160915230883, 8.829972628938167},
            {40.0, 1, 9.0, 3.0, 0.0, 0.0, 2353.836136598177, 0.0, 8.753854227069406, 3.0784980860882687},
            {120.0, 1, 9.0, 3.0, 0.0, 0.0, 371166.47693963896, 0.0, 7.281400335809487, 2.9711801593495215},
            {40.0, 1, 15.0, 4.0, 3.0, 0.0, 4773.3471656268675, 41062.90758338792, 8.47547381267984, 7.016285065470593},
            {120.0, 1, 15.0, 4.0, 3.0, 0.0, 612034.3704232932, 1120261.6679457128, 7.058908822255405, 6.568039122206599},
            {40.0, 2, 12.0, 4.0, 0.0, 0.0, 32723.620498462482, 0.0, 8.590873838765422, 4.058742767928774},
            {120.0, 2, 12.0, 4.0, 0.0, 0.0, 3511318.7207185915, 0.0, 7.1572005426523, 3.77931452545502},
            {40.0, 2, 25.0, 5.0, 6.0, 0.0, 70432.84965940446, 30043.729889254424, 8.354282310277439, 11.025586991912377},
            {120.0, 2, 25.0, 5.0, 6.0, 0.0, 7085555.232699319, 879637.6613621444, 6.938096024193306, 10.2411626326594},
            {40.0, 0, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 114.9644369353397, 1497.8509241867364, 9.197652372212415, 2.026960847826802},
            {40.0, 0, 5.0, 1.5, 0.5, 4.5, 4615860.241000274, 594302.690782007, 5.7024405940943375, 4.983746623737458},
            {40.0, 0, 5.0, 1.5, 0.5, 5.0, 6439809.793660646, 671962.7261350051, 3.026415865430781, 5.001336364406697},
            {40.0, 0, 5.0, 1.5, 0.5, 10.0, 6444957.475296628, 672148.1739595891, -0.539732476503872, 10.00000034027725},
            {120.0, 0, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 124335.138630448, 67921.45995256535, 7.606738088787423, 1.9726938252355664},
            {120.0, 0, 5.0, 1.5, 0.5, 4.5, 12979824.591165124, 1206801.103652736, 5.6713925501666775, 4.906802767072568},
            {120.0, 0, 5.0, 1.5, 0.5, 5.0, 16426029.311992815, 1475559.042429046, 3.075267710733624, 5.001142932393821},
            {120.0, 0, 5.0, 1.5, 0.5, 10.0, 16435462.250943173, 1476390.9489193037, -0.5142352787337883, 10.000000285010941},
            {40.0, 1, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 2849.586398126658, 5448.969837346869, 8.627430406954154, 2.045485796759727},
            {40.0, 1, 5.0, 1.5, 0.5, 4.5, 4600256.433649125, 593096.5482742583, 5.71244635984851, 4.988281026531065},
            {40.0, 1, 5.0, 1.5, 0.5, 5.0, 6439797.270197791, 671964.942097846, 3.0236634382484047, 5.001337630687098},
            {40.0, 1, 5.0, 1.5, 0.5, 10.0, 6444957.463905008, 672148.1742701693, -0.5397324768819446, 10.0000003426975},
            {120.0, 1, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 385631.9419230312, 163183.336366498, 7.19087911418549, 1.9127151034035685},
            {120.0, 1, 5.0, 1.5, 0.5, 4.5, 13468705.921594186, 1260791.0999672692, 5.555982280629375, 4.8438530814467855},
            {120.0, 1, 5.0, 1.5, 0.5, 5.0, 16426700.745542485, 1475629.6306707652, 3.0392111221471008, 5.001057747258261},
            {120.0, 1, 5.0, 1.5, 0.5, 10.0, 16435462.231037589, 1476390.9502545125, -0.5142352837127139, 10.00000028637546},
            {40.0, 2, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 15820.222205164559, 3391.265530004548, 8.517434093532705, 2.049020416299599},
            {40.0, 2, 5.0, 1.5, 0.5, 4.5, 8686664.642033016, 492881.8759556103, 5.029822024922941, 4.99813408463102},
            {40.0, 2, 5.0, 1.5, 0.5, 5.0, 12680322.75651702, 517493.88471298787, 2.66443816145467, 5.003071722808426},
            {40.0, 2, 5.0, 1.5, 0.5, 10.0, 12705425.404152486, 517605.6959870215, -0.5397326009252696, 10.00000178026285},
            {120.0, 2, 5.0, 1.5, 0.5, 4.9999999999999996E-6, 1603400.0537065833, 99969.50747582865, 7.10941210289587, 1.851610390951494},
            {120.0, 2, 5.0, 1.5, 0.5, 4.5, 23837489.791133948, 1027452.6618393377, 5.107926186180412, 4.936538660604764},
            {120.0, 2, 5.0, 1.5, 0.5, 5.0, 32350824.886581913, 1136424.026943991, 2.734836981475466, 5.002469791655135},
            {120.0, 2, 5.0, 1.5, 0.5, 10.0, 32400461.527712308, 1136934.3138751304, -0.5142353790155871, 10.000001313512742},
    };

    /** From a list that names every other base too. */
    @Test void oneAmineAloneIsTheLawOfOneAmine() {
        double worst = 0, anion = 0;
        int evaluations = 0, above = 0;
        for (double[] p : ONE_AMINE) {
            int amine = (int) p[1];
            double[] totals = new double[MASTERS];
            totals[amine] = p[2]; totals[CO2] = p[3]; totals[H2S] = p[4];
            var state = solve(PLAN, p[0] + 273.15, totals, null, p[5], 0);
            String at = Arrays.toString(p);
            assertTrue(state.converged, at);
            var record = AqueousPlanTest.RECORDS.masters().values().stream().filter(m -> m.compound().equals(COMPOUNDS.get(amine))).findFirst().orElseThrow();
            assertEquals(p[2] > record.pairCap(), state.outsideRange, at);
            if (state.outsideRange) above++;
            for (double[] pair : new double[][] {{p[6], state.pressure(CO2)}, {p[7], state.pressure(H2S)}, {p[8], state.pH}, {p[9], state.ionicStrength}}) {
                if (p[5] > 0) anion = Math.max(anion, apart(pair[0], pair[1]));
                else worst = Math.max(worst, apart(pair[0], pair[1]));
            }
            evaluations = Math.max(evaluations, state.evaluations);
        }
        System.out.printf(Locale.ROOT, "AQUEOUS one amine: %d states, worst difference from its law %.1e; at most %d evaluations%n", ONE_AMINE.length, worst, evaluations);
        assertEquals(108, ONE_AMINE.length);
        assertEquals(12, above, "above the caps");
        assertTrue(worst < 1e-11, "worst " + worst);
        assertTrue(anion < 1e-10, "worst with the anion " + anion);
    }

    /** A gas's pressure rises with its loading, above the cap of the pair terms too, with the temperature and with the other gas. */
    @Test void aPressureRisesWithItsLoadingTheTemperatureAndTheOtherGas() {
        double[][] solutions = {{MEA, 7}, {MEA, 16}, {DEA, 4}, {DEA, 14}, {MDEA, 8.4}, {MDEA, 19}};
        for (double[] solution : solutions) for (double kelvin : new double[] {298.15, 313.15, 353.15, 393.15}) for (int gas : new int[] {CO2, H2S}) {
            double last = 0;
            for (int i = 0; i <= 24; i++) {
                double loading = i == 24 ? 1.2 : .01 + .05 * i;
                double[] totals = new double[MASTERS];
                totals[(int) solution[0]] = solution[1]; totals[gas] = loading * solution[1];
                String at = Arrays.toString(solution) + " " + kelvin + " K, gas " + gas + ", loading " + loading;
                double here = solve(PLAN, kelvin, totals, null, 0, 0).pressure(gas);
                assertTrue(here > last, at);
                assertTrue(solve(PLAN, kelvin + 10, totals, null, 0, 0).pressure(gas) > here, "warmer, " + at);
                totals[gas == CO2 ? H2S : CO2] = .1 * solution[1];
                assertTrue(solve(PLAN, kelvin, totals, null, 0, 0).pressure(gas) > here, "with the other gas, " + at);
                last = here;
            }
        }
    }

    /** The column takes its derivatives by differences at relative steps of 1e-6. */
    @Test void thePressuresAreSmoothAtTheColumnsSteps() {
        double[][] waters = {totals(7, 0, 0, 0, 1.75, 1.75), totals(0, 4, 0, 0, .04, .04), totals(0, 0, 8.4, 0, 6.7, .8), totals(0, 0, 0, .3, .05, .2), totals(0, 0, 7, .1, .7, .7)};
        for (double[] water : waters) for (int input = -1; input < HCL; input++) if (input < 0 || water[input] > 0) for (int gas : new int[] {NH3, CO2, H2S}) if (water[gas] > 0)
            assertEquals(slope(water, input, gas, 1e-5), slope(water, input, gas, 1e-6), 1e-5 * Math.max(1, Math.abs(slope(water, input, gas, 1e-5))), Arrays.toString(water) + ", input " + input + ", gas " + gas);
    }

    /** d ln p over d ln of the total {@code input}, or of the temperature below 0, at 373.15 K. */
    private static double slope(double[] water, int input, int gas, double step) {
        double[] log = new double[2];
        for (int side = 0; side < 2; side++) {
            double by = side == 0 ? 1 + step : 1 - step;
            double[] totals = water.clone();
            if (input >= 0) totals[input] *= by;
            log[side] = Math.log(solve(PLAN, 373.15 * (input < 0 ? by : 1), totals, null, 0, 0).pressure(gas));
        }
        return (log[0] - log[1]) / Math.log((1 + step) / (1 - step));
    }

    /** A total of zero, of either sign, leaves no trace of its master: the bits are those of a list that does not name it. */
    @Test void aMasterAtZeroIsNotThere() {
        var alone = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of("Monoethanolamine", "CarbonDioxide", "Water"), AqueousPlanTest.TAGS);
        var few = solve(alone, 353.15, new double[] {7, 2}, null, 0, 0);
        double[] totals = totals(7, -0.0, 0, -0.0, 2, 0);
        var all = solve(PLAN, 353.15, totals, null, -0.0, 0);
        assertEquals(few.pressure(1), all.pressure(CO2));
        assertEquals(few.pH, all.pH);
        assertEquals(few.bound(1, 0), all.bound(CO2, MEA));
        for (int m : new int[] {DEA, MDEA, NH3, H2S, HCL}) for (double v : new double[] {all.pressure(m), all.molecular(m), all.tagged(m), all.molecule(m), all.masterActivity(m)})
            assertEquals(0, v, PLAN.master(m));
        assertEquals(1, all.masterActivityCoefficient(NH3));
    }

    // ---- 2. Mixtures are the script's.

    /**
     * {@code point <C> --MEA= --DEA= --MDEA= --NH3= --CO2= --H2S= --anion= --cation=}: sour water, MDEA with ammonia, MEA with
     * MDEA, and three and four bases; then the pressures of carbon dioxide, hydrogen sulfide and ammonia (Pa), the pH and the
     * ionic strength. Each state was made with {@code --density=} and its temperature's row of {@link #DENSITIES}, the engine's
     * density of water, for the script's own stand-in differs by up to 8e-4; the script's passes stop at 1e-10.
     */
    private static final double[][] POINTS = {
            {40, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 2553.5236673111826, 330.27083930333566, 8.690432820948981, 0.19812085523675155},
            {40, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 1350.4370190118734, 6085.863445569493, 159.81949582761933, 8.294604790611123, 0.24786628394613333},
            {40, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 5553.243891377022, 175.45125609464907, 8.335730351219791, 0.2458782904796301},
            {40, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 1595.6866701924898, 11439.257936489068, 2565.7885206508, 8.767788021775965, 2.045714058442672},
            {95, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 41674.577927024824, 2541.949650501791, 7.497438167662426, 0.18440921004721436},
            {95, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 38738.75834978344, 66936.67130988571, 1702.0599259746184, 7.257386115004231, 0.22113367346922674},
            {95, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 68812.96727747365, 1666.1878136773964, 7.242743889953499, 0.22423302146575577},
            {95, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 99180.73475477692, 164151.57180855944, 22086.891177063742, 7.6303913284352065, 1.9383823963433808},
            {110, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 73449.1295284894, 4120.996060405479, 7.267925937121299, 0.17445524995579315},
            {110, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 74431.99425805261, 105093.94028583949, 3028.8448111098387, 7.073219988317197, 0.20647694393143992},
            {110, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 110353.51343750526, 2901.697679860186, 7.0455214248312314, 0.2116008311042609},
            {110, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 236545.46748099767, 295997.29300872603, 35675.94033112247, 7.395910778809618, 1.8804953085050882},
            {125, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 117294.19994961057, 6533.432576606511, 7.077464806967083, 0.1606058524765882},
            {125, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 127559.92773556402, 151732.72613029968, 5212.647435923084, 6.923008913648056, 0.1877358317281938},
            {125, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 162161.8070245435, 4896.988365425804, 6.881105531580187, 0.19552032367159797},
            {125, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 499391.6535958809, 493488.03227320383, 56041.35871372751, 7.195309655398383, 1.793211842835177},
            {40, 0, 0, 6.86601, 0.001, 0.7, 0.7, 0, 0, 6098.637327622888, 2549.7065610582576, 0.6637781660993538, 8.678936897442833, 1.4121610728479654},
            {40, 0, 0, 6.86601, 0.1, 0.7, 1, 0, 0, 6582.01123734708, 4198.999202556076, 59.8333557207923, 8.6081893564721, 1.709189642180024},
            {40, 0, 0, 6.86601, 0.5, 0, 1, 0, 0, 0, 2192.511635313777, 641.4075624106533, 8.911724632594133, 0.9983461522860139},
            {40, 0, 0, 6.86601, 0.5, 2, 1, 0.1, 0, 19344.875485071352, 5570.373990561253, 189.63228460646084, 8.46477363038967, 3.1297676709281186},
            {115, 0, 0, 6.86601, 0.001, 0.7, 0.7, 0, 0, 476608.12114957196, 64643.9970479263, 14.37956196802386, 7.342723167063408, 1.3400797774838407},
            {115, 0, 0, 6.86601, 0.1, 0.7, 1, 0, 0, 518468.6397204107, 104806.31234461306, 1290.1556807929142, 7.27473764901308, 1.6227346408241066},
            {115, 0, 0, 6.86601, 0.5, 0, 1, 0, 0, 0, 62873.815072434656, 10004.55360488984, 7.529324538351875, 0.9776544049979},
            {115, 0, 0, 6.86601, 0.5, 2, 1, 0.1, 0, 1548156.5863654462, 131645.57476060433, 4630.613954654842, 7.143415586447907, 2.9494191364104636},
            {40, 1.5, 0, 5, 0, 2, 0, 0, 0, 8970.04460651269, 0, 0, 8.580197262517517, 2.0343404112640973},
            {40, 1.5, 0, 5, 0, 1, 1, 0, 0, 2658.1380150825917, 5489.279219104656, 0, 8.613409910372935, 2.0061080778748717},
            {40, 1.5, 0, 5, 0, 3, 0.5, 0.2, 0, 32365.571954656632, 6588.501298010873, 0, 8.21829663922441, 3.7406357139497763},
            {40, 1.5, 0, 5, 0, 0, 2, 0, 0, 0, 7428.943732736861, 0, 8.783507794640611, 1.9942433616353015},
            {120, 1.5, 0, 5, 0, 2, 0, 0, 0, 1100637.0802941439, 0, 0, 7.273261337329941, 1.9196099035483831},
            {120, 1.5, 0, 5, 0, 1, 1, 0, 0, 505011.04204836494, 140730.51457357433, 0, 7.271699951236038, 1.9114406895100517},
            {120, 1.5, 0, 5, 0, 3, 0.5, 0.2, 0, 3068109.390703848, 133880.50745263937, 0, 6.951895841781928, 3.457810576418788},
            {120, 1.5, 0, 5, 0, 0, 2, 0, 0, 0, 254325.4033500515, 0, 7.316890244806329, 1.9095675637588132},
            {40, 2, 2, 0, 0.5, 1, 0, 0, 0, 84.53207561369345, 0, 1026.8457278812925, 9.399734585202795, 1.0429262228485752},
            {40, 2, 2, 0, 0.5, 2, 1, 0, 0, 50658.64922440802, 63434.69901746513, 69.14484039877222, 7.859998243617749, 2.9698402886569335},
            {40, 2, 2, 0, 0.5, 1, 0.5, 0, 0.2, 146.95927869705892, 1373.8541846995392, 852.0631896765811, 9.221831071000144, 1.5358996081388618},
            {100, 2, 2, 0, 0.5, 1, 0, 0, 0, 12176.36215221981, 0, 8877.1948640845, 8.170786540976406, 1.010105486178594},
            {100, 2, 2, 0, 0.5, 2, 1, 0, 0, 985008.6983867425, 401463.6548484367, 1710.4009933191521, 7.046302555455918, 2.7596202387259545},
            {100, 2, 2, 0, 0.5, 1, 0.5, 0, 0.2, 19444.711538935084, 24615.621565216283, 7676.203685898038, 8.006267645438985, 1.4987269371661325},
            {40, 1, 1, 3, 0.4, 2, 1, 0, 0, 20429.799859483206, 16992.83482238482, 115.1980416893317, 8.236880949334132, 3.024776382745596},
            {100, 1, 1, 3, 0.4, 2, 1, 0, 0, 670686.0970413239, 169853.31314429446, 1950.4936129594537, 7.251615990023035, 2.8851334363966847},
    };

    /** °C and g/cm3. */
    private static final double[][] DENSITIES = {{40, .992183149229427}, {95, .9618873344223692}, {100, .9583542772933428}, {110, .9509496929966694},
            {115, .9470819028822236}, {120, .9431056804733399}, {125, .9390220365903956}};

    private static AqueousState point(double[] p) {
        return solve(PLAN, p[0] + 273.15, totals(p[1], p[2], p[3], p[4], p[5], p[6]), null, p[7], p[8]);
    }

    @Test void theMixturesAreTheScripts() {
        double worst = 0;
        for (double[] p : POINTS) {
            var state = point(p);
            assertTrue(state.converged, Arrays.toString(p));
            for (double[] pair : new double[][] {{p[9], state.pressure(CO2)}, {p[10], state.pressure(H2S)}, {p[11], state.pressure(NH3)}, {p[12], state.pH}, {p[13], state.ionicStrength}}) {
                near(pair[0], pair[1], 1e-10, Arrays.toString(p));
                worst = Math.max(worst, apart(pair[0], pair[1]));
            }
        }
        System.out.printf(Locale.ROOT, "AQUEOUS mixtures: %d states, worst difference from the script %.1e%n", POINTS.length, worst);
        assertEquals(40, POINTS.length);
        var water = new com.wormzjl.icheme.science.thermo.water.Iapws97Region1.Liquid();
        for (double[] row : DENSITIES) near(row[1], AqueousLaw.waterDensity(row[0] + 273.15, water), 1e-14, row[0] + " °C: the density behind its states");
        for (double[] p : POINTS) assertTrue(Arrays.stream(DENSITIES).anyMatch(row -> row[0] == p[0]));
    }

    /** °C and mol/kg of a strong anion in a water of 0.3 mol/kg of ammonia and 0.2 of hydrogen sulfide; the two pressures (Pa) of the method of Edwards 1978 ({@code tools/amine-absorption/sour-water-law.mjs}). */
    private static final double[][] EDWARDS = {
            {95.0, 0.0, 2509.373795658784, 37908.228253152236},
            {95.0, 0.05, 1626.5127571765502, 64325.46728807879},
            {95.0, 0.1, 922.4844251006615, 112571.36951668435},
            {105.0, 0.0, 3449.205050297739, 56156.740430089136},
            {105.0, 0.05, 2342.001635157698, 89686.57581273458},
            {105.0, 0.1, 1439.111936508741, 143610.59608199925},
            {115.0, 0.0, 4690.666584933666, 80533.3807111494},
            {115.0, 0.05, 3329.3727732795246, 121354.01493316585},
            {115.0, 0.1, 2187.640737744369, 180273.04546677886},
            {125.0, 0.0, 6311.388961542472, 111741.95551980754},
            {125.0, 0.05, 4664.730379889555, 159634.5681747352},
            {125.0, 0.1, 3239.088154923848, 222730.22631632586},
    };

    /** Weiland's constants and one activity form in place of Edwards' and Bromley's: no pin, a band (plan section 4). */
    @Test void sourWaterStaysNearEdwards() {
        double[] low = {9, 9}, high = {-9, -9};
        for (double[] p : EDWARDS) {
            var state = solve(PLAN, p[0] + 273.15, totals(0, 0, 0, .3, 0, .2), null, p[1], 0);
            double[] moved = {state.pressure(NH3) / p[2] - 1, state.pressure(H2S) / p[3] - 1};
            for (int g = 0; g < 2; g++) { low[g] = Math.min(low[g], moved[g]); high[g] = Math.max(high[g], moved[g]); }
        }
        System.out.printf(Locale.ROOT, "AQUEOUS sour water over Edwards: ammonia %+.1f to %+.1f %%, hydrogen sulfide %+.1f to %+.1f %%%n", 100 * low[0], 100 * high[0], 100 * low[1], 100 * high[1]);
        assertTrue(low[0] > 0 && high[0] < .08 && low[1] > -.03 && high[1] < .11);
    }

    // ---- 3. The two links to the other phases.

    /** A vessel at the tray's fugacities, whose gas and oil hold molecules too, has the tray's water. */
    @Test void aVesselAtATraysPressuresHoldsTheSameIons() {
        double worst = 0;
        for (double[] p : POINTS) {
            var tray = point(p);
            double[] totals = totals(p[1], p[2], p[3], p[4], p[5], p[6]), capacities = new double[MASTERS];
            Arrays.fill(capacities, AqueousLaw.IN_WATER);
            for (int gas : new int[] {NH3, CO2, H2S}) if (totals[gas] > 0) {
                // 3 mol of the gas in every phase for each in the water, over a kilogram of water.
                double everywhere = 3 * tray.molecule(gas);
                capacities[gas] = everywhere / tray.masterActivity(gas);
                totals[gas] += everywhere - tray.molecule(gas);
            }
            var vessel = solve(PLAN, p[0] + 273.15, totals, capacities, p[7], p[8]);
            for (int gas : new int[] {NH3, CO2, H2S}) {
                worst = Math.max(worst, apart(tray.pressure(gas), vessel.pressure(gas)));
                worst = Math.max(worst, apart(3 * tray.molecule(gas) + tray.molecular(gas) - tray.molecule(gas), vessel.molecular(gas)));
                worst = Math.max(worst, apart(tray.tagged(gas), vessel.tagged(gas)));
            }
            for (int i = 0; i < PLAN.species.size(); i++) worst = Math.max(worst, apart(tray.molality(i), vessel.molality(i)));
        }
        System.out.printf(Locale.ROOT, "AQUEOUS vessel link: worst difference from the tray %.1e%n", worst);
        assertTrue(worst < 1e-10, "worst " + worst);
    }

    /**
     * The capacity the network's numbers give, {@code F} in Pa a mole and {@code W} in kg. A gas the vessel holds none of has no
     * {@code F}: its capacity is infinite, and the solve that does not hold it goes on.
     */
    @Test void aVesselsCapacityComesFromItsFugacityPerMole() {
        double kelvin = 333.15, water = 250;
        var tray = solve(PLAN, kelvin, totals(0, 0, 0, .3, .05, .2), null, 0, 0);
        double[] totals = new double[MASTERS], capacities = new double[MASTERS];
        for (int m = 0; m < MASTERS; m++) {
            boolean held = m == NH3 || m == CO2 || m == H2S;
            // 4 mol of the molecule in the vessel for each in its water.
            double mol = 4 * tray.molecule(m) * water;
            capacities[m] = PLAN.capacity(m, held ? tray.pressure(m) / mol : 0, water, kelvin);
            totals[m] = held ? mol / water + (new double[] {.3, .05, .2}[m - NH3] - tray.molecule(m)) : 0;
        }
        assertEquals(AqueousLaw.IN_WATER, capacities[MEA]);
        assertEquals(Double.POSITIVE_INFINITY, capacities[HCL]);
        var vessel = solve(PLAN, kelvin, totals, capacities, 0, 0);
        assertTrue(vessel.converged);
        for (int gas : new int[] {NH3, CO2, H2S}) {
            near(tray.pressure(gas), vessel.pressure(gas), 1e-10, PLAN.master(gas));
            near(4 * tray.molecule(gas) + tray.molecular(gas) - tray.molecule(gas), vessel.molecular(gas), 1e-10, PLAN.master(gas));
        }
        near(tray.pH, vessel.pH, 1e-10, "pH");
        assertThrows(IllegalArgumentException.class, () -> solve(PLAN, kelvin, totals(0, 0, 0, .3, 0, 0), new double[] {0, 0, 0, Double.POSITIVE_INFINITY, 0, 0, 0}, 0, 0), "a gas it holds");
    }

    // ---- 4. The homes.

    @Test void oneAmineBindsAllTheIonisedGas() {
        for (int amine : new int[] {MEA, DEA, MDEA}) for (double kelvin : new double[] {313.15, 393.15}) for (double loading : new double[] {.001, .2, .45}) {
            double[] totals = new double[MASTERS];
            totals[amine] = 5; totals[CO2] = 5 * loading; totals[H2S] = 5 * loading;
            var s = solve(PLAN, kelvin, totals, null, 0, 0);
            double carbamate = amine == MDEA ? 0 : held(s, amine == MEA ? "monoethanolamine_carbamate" : "diethanolamine_carbamate");
            assertEquals(held(s, "bisulfide"), s.bound(H2S, amine), "to the bit: the share is 1");
            assertEquals(carbamate + (held(s, "bicarbonate") + held(s, "carbonate")), s.bound(CO2, amine), 1e-15 * totals[CO2]);
            assertEquals(0, s.tagged(CO2));
            assertEquals(0, s.tagged(H2S));
            assertEquals(s.molecule(H2S), s.molecular(H2S));
        }
    }

    /** On a list without an acid gas nothing binds: an amine has no tag, so protonated or not it is its own compound. */
    @Test void anAmineWithoutAGasKeepsItself() {
        var plan = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of("Monoethanolamine", "HydrogenChloride", "Water"), AqueousPlanTest.TAGS);
        var s = solve(plan, 313.15, new double[] {1, .5}, null, 0, 0);
        near(.5, s.molality(plan.speciesOf("monoethanolamine_protonated")), 1e-3, "half of it is protonated");
        assertEquals(1, s.molecular(0), 1e-15);
        assertEquals(0, s.tagged(0));
        near(.5, s.tagged(1), 1e-15, "chloride");
        assertEquals(1, solve(plan, 313.15, new double[] {1, 0}, null, .5, 0).molecular(0), 1e-15, "with an anion the caller gives");
    }

    /** Over several cations a gas's ions are shared by charge: an amine's part to its compound, ammonia's and a strong ion's to the tag. */
    @Test void theCationsShareAGasesIons() {
        for (double kelvin : new double[] {313.15, 383.15}) {
            var two = solve(PLAN, kelvin, totals(0, 0, 1.5, 1, 0, 1.2), null, 0, 0);
            double amine = held(two, "methyldiethanolamine_protonated"), ammonium = held(two, "ammonium"), ions = held(two, "bisulfide");
            assertTrue(amine > .05 && ammonium > .2);
            near(ions * amine / (amine + ammonium), two.bound(H2S, MDEA), 1e-14, "with ammonia, bound");
            near(ions * ammonium / (amine + ammonium), two.tagged(H2S), 1e-14, "with ammonia, tag");

            var strong = solve(PLAN, kelvin, totals(0, 0, 3, 0, 0, 1.2), null, 0, .4);
            amine = held(strong, "methyldiethanolamine_protonated"); ions = held(strong, "bisulfide");
            near(ions * amine / (amine + .4), strong.bound(H2S, MDEA), 1e-14, "with a strong cation, bound");
            near(ions * .4 / (amine + .4), strong.tagged(H2S), 1e-14, "with a strong cation, tag");

            var many = solve(PLAN, kelvin, totals(1, 0, 2, .5, 1, .8), null, 0, .3);
            double mea = held(many, "monoethanolamine_protonated"), mdea = held(many, "methyldiethanolamine_protonated"), all = mea + mdea + held(many, "ammonium") + .3;
            double sulfide = held(many, "bisulfide"), carbon = held(many, "bicarbonate") + held(many, "carbonate") + held(many, "ammonia_carbamate");
            near(sulfide * mea / all, many.bound(H2S, MEA), 1e-14, "two amines, sulfide");
            near(sulfide * mdea / all, many.bound(H2S, MDEA), 1e-14, "two amines, sulfide");
            near(held(many, "monoethanolamine_carbamate") + carbon * mea / all, many.bound(CO2, MEA), 1e-14, "two amines, carbon");
            near(carbon * mdea / all, many.bound(CO2, MDEA), 1e-14, "two amines, carbon");
        }
    }

    /** 1 mol of amine to 2 million of ammonia: the compounds hold a trace, the tags the rest. */
    @Test void aTraceOfAmineInSourWaterHoldsATrace() {
        var s = solve(PLAN, 313.15, totals(0, 0, 1e-6, 2, .3, .8), null, 0, 0);
        assertTrue(s.bound(H2S, MDEA) > 0 && s.bound(CO2, MDEA) > 0 && s.bound(H2S, MDEA) + s.bound(CO2, MDEA) < 1e-6);
        near(.8 - s.molecular(H2S), s.tagged(H2S), 1e-5, "bisulfide");
        near(held(s, "ammonium") + held(s, "ammonia_carbamate"), s.tagged(NH3), 1e-15, "ammonium");
    }

    /** Any mixture, strong ions among it: solved, its elements and charges closed, no compound above its amine. */
    @Test void fiveThousandRandomWaters() {
        var random = new Random(20261226);
        double element = 0, charge = 0; int most = 0, passes = 0;
        for (int k = 0; k < 5000; k++) {
            double[] totals = new double[MASTERS];
            double kelvin = 283.15 + 130 * random.nextDouble();
            for (int m : new int[] {MEA, DEA, MDEA}) if (random.nextInt(3) == 0) totals[m] = random.nextInt(4) == 0 ? Math.pow(10, -8 * random.nextDouble()) : 3 * random.nextDouble();
            for (int m : new int[] {NH3, CO2, H2S}) if (random.nextInt(3) > 0) totals[m] = random.nextInt(4) == 0 ? Math.pow(10, -8 * random.nextDouble()) : 2 * random.nextDouble();
            if (random.nextInt(4) == 0) totals[HCL] = Math.pow(10, -6 * random.nextDouble());
            double anion = random.nextInt(4) == 0 ? .5 * random.nextDouble() : 0, cation = random.nextInt(4) == 0 ? .5 * random.nextDouble() : 0;
            double[] capacities = new double[MASTERS];
            for (int m = 0; m < MASTERS; m++) capacities[m] = m >= NH3 && random.nextBoolean() ? Math.pow(10, 3 - 5 * random.nextDouble()) : AqueousLaw.IN_WATER;
            var s = solve(PLAN, kelvin, totals, capacities, anion, cation);
            String at = k + ": " + kelvin + " K " + Arrays.toString(totals) + " " + Arrays.toString(capacities) + " " + anion + " " + cation;
            assertTrue(s.converged, at);
            most = Math.max(most, s.evaluations); passes = Math.max(passes, s.passes);
            for (int m = 0; m < MASTERS; m++) {
                double sum = s.molecular(m) + s.tagged(m), bound = 0;
                for (int amine : new int[] {MEA, DEA, MDEA}) sum += s.bound(m, amine);
                for (int gas : new int[] {CO2, H2S}) bound += s.bound(gas, m);
                sum += bound;
                assertTrue(bound <= totals[m] * (1 + 1e-12) && s.molecular(m) >= 0 && s.tagged(m) >= 0, at + " " + PLAN.master(m) + ": bound " + bound);
                double off = apart(totals[m], sum);
                assertTrue(off < 1e-12, at + " " + PLAN.master(m) + ": " + off);
                element = Math.max(element, off);
            }
            double positive = cation, negative = anion;
            for (int i = 0; i < PLAN.species.size(); i++) {
                double z = PLAN.species.get(i).charge() * s.molality(i);
                if (z > 0) positive += z; else negative -= z;
            }
            charge = Math.max(charge, Math.abs(positive - negative) / positive);
        }
        System.out.printf(Locale.ROOT, "AQUEOUS random: elements close to %.1e, charges to %.1e; at most %d evaluations in %d passes%n", element, charge, most, passes);
        assertTrue(charge < 1e-10, "charge " + charge);
    }

    // ---- The algebras.

    /** The general algebra on the same water: a species of three masters that is all but absent takes the closed forms away. */
    @Test void theGeneralAlgebraGivesTheClosedForms() {
        var records = AqueousPlanTest.RECORDS;
        var constants = new java.util.HashMap<>(records.constants());
        constants.put("none", new AqueousRecords.Constant("none", "r1", "A test's.", 0, 0, -400, 0, 0, 0, Double.POSITIVE_INFINITY));
        var species = new java.util.HashMap<>(records.species());
        species.put("ring", new AqueousRecords.Species("ring", "r1", "A test's.", java.util.Map.of("monoethanolamine", 1, "diethanolamine", 1, "ammonia", 1), 1, 0, -1, 4, java.util.Map.of("none", 1), Double.POSITIVE_INFINITY));
        species.put("pair", new AqueousRecords.Species("pair", "r1", "A test's.", java.util.Map.of("monoethanolamine", 1, "ammonia", 1), 1, 0, -1, 4, java.util.Map.of("none", 1), Double.POSITIVE_INFINITY));
        var general = AqueousPlan.of(new AqueousRecords(records.masters(), species, constants, records.pairs(), records.strongIons(), records.solids(), records.attacks(), records.hardness()), COMPOUNDS, AqueousPlanTest.TAGS);
        assertEquals(AqueousPlan.Algebra.GENERAL, general.parts(0b011011).getFirst().algebra());
        double worst = 0;
        for (double[] p : POINTS) if (p[1] > 0 && p[2] > 0) {
            var closed = point(p);
            var other = solve(general, p[0] + 273.15, totals(p[1], p[2], p[3], p[4], p[5], p[6]), null, p[7], p[8]);
            assertTrue(other.converged, Arrays.toString(p));
            for (int m = 0; m < MASTERS; m++) worst = Math.max(worst, Math.max(apart(closed.masterActivity(m), other.masterActivity(m)), apart(closed.tagged(m), other.tagged(m))));
        }
        System.out.printf(Locale.ROOT, "AQUEOUS general algebra: worst difference from the star %.1e%n", worst);
        assertTrue(worst < 1e-10, "worst " + worst);
    }

    /** Ions of three masters and of one twice, a set of records with no closed form: the balances close. */
    @Test void aMadeUpChemistrySolves() {
        var plan = AqueousPlan.of(AqueousPlanTest.madeUp(), List.of("Water", "Monoethanolamine", "Ammonia", "CarbonDioxide", "HydrogenSulfide"), AqueousPlanTest.TAGS);
        var random = new Random(7);
        for (int k = 0; k < 300; k++) {
            double[] totals = {4 * random.nextDouble(), 2 * random.nextDouble(), 2 * random.nextDouble(), 2 * random.nextDouble()};
            var s = solve(plan, 300 + 90 * random.nextDouble(), totals, null, 0, 0);
            String at = Arrays.toString(totals);
            assertTrue(s.converged, at);
            for (int m = 0; m < 4; m++) {
                double sum = s.molecule(m);
                for (int i = 0; i < plan.species.size(); i++) sum += plan.species.get(i).masters().getOrDefault(plan.master(m), 0) * s.molality(i);
                near(totals[m], sum, 1e-11, at + " " + plan.master(m));
            }
            double positive = 0, negative = 0;
            for (int i = 0; i < plan.species.size(); i++) { double z = plan.species.get(i).charge() * s.molality(i); if (z > 0) positive += z; else negative -= z; }
            near(positive, negative, 1e-11, at + " charges");
        }
    }

    // ---- 6. Hydrogen chloride.

    /** Its pressure over an acid at 25 °C, the mean activity coefficient squared, against the network's Bromley form. */
    @Test void hydrogenChlorideKeepsItsPressure() {
        double[] molality = {.001, .003, .01, .03, .1, .3, .5, 1, 1.5, 2, 2.5, 3};
        var text = new StringBuilder();
        for (double m : molality) {
            double[] totals = new double[MASTERS];
            totals[HCL] = m;
            var s = solve(PLAN, 298.15, totals, null, 0, 0);
            double gamma = bromley(s.ionicStrength), ratio = s.activityCoefficient(PLAN.speciesOf("hydrogen_ion")) * s.activityCoefficient(PLAN.speciesOf("chloride")) / (gamma * gamma);
            text.append(String.format(Locale.ROOT, " %s: %.3f", m, ratio));
            assertTrue(ratio > .94 && ratio < 1.051, "at " + m + ": " + ratio);
            near(m, s.tagged(HCL), 1e-15, "all of it is chloride");
            assertEquals(0, s.molecular(HCL));
            assertEquals(0, s.molecule(HCL));
            // The record's K = gamma^2 h m / f, f in atm.
            near(s.pressure(HCL) / AqueousLaw.ATMOSPHERE * 2.03e6, ratio * gamma * gamma * held(s, "hydrogen_ion") * held(s, "chloride"), 1e-12, "pressure at " + m);
        }
        System.out.println("AQUEOUS hydrogen chloride's pressure over today's, by mol/kg:" + text);
    }

    /**
     * Its slope and its link in a vessel, the acid half in the gas and half ions, against Bromley's form with the coefficient of the network's
     * record before. The constant is the same; the two part by the activity form: this one's Debye-Hückel slope follows the
     * temperature (0.60 at 100 °C), that one's stays at 25 °C's 0.511.
     */
    @Test void aVesselsHydrogenChlorideIsNearBromleys() {
        double water = 20;
        for (double celsius : new double[] {25, 60, 100}) {
            double kelvin = celsius + 273.15, constant = PLAN.constants[PLAN.constant[PLAN.speciesOf("chloride")][0]].at(kelvin);
            near(2.03e6 * Math.exp(9000 * (1 / kelvin - 1 / 298.15)), constant, 1e-12, "the constant at " + celsius);
            double low = celsius == 25 ? .94 : celsius == 60 ? .88 : .8, high = celsius == 25 ? 1.051 : 1;
            var text = new StringBuilder();
            for (double m : new double[] {.01, .03, .1, .3, 1, 2, 3}) {
                // As much of the acid in the gas as in the water.
                double[] totals = new double[MASTERS], capacities = new double[MASTERS];
                Arrays.fill(capacities, AqueousLaw.IN_WATER);
                totals[HCL] = m;
                double fugacityPerMole = solve(PLAN, kelvin, totals, null, 0, 0).pressure(HCL) / (m * water);
                totals[HCL] = 2 * m;
                capacities[HCL] = PLAN.capacity(HCL, fugacityPerMole, water, kelvin);
                var s = solve(PLAN, kelvin, totals, capacities, 0, 0);
                near(m, s.tagged(HCL), 1e-10, "ions at " + m);
                near(s.molecular(HCL) * water * fugacityPerMole, s.pressure(HCL), 1e-12, "the gas's fugacity");
                double gamma = bromley(m), ratio = s.pressure(HCL) / (gamma * gamma * m * m / constant * AqueousLaw.ATMOSPHERE);
                text.append(String.format(Locale.ROOT, " %s: %.3f", m, ratio));
                assertTrue(ratio > low && ratio < high, celsius + " °C, " + m + " mol/kg: " + ratio);
            }
            System.out.println("AQUEOUS hydrogen chloride in a vessel over Bromley's form at " + celsius + " °C, by mol/kg:" + text);
        }
    }

    /** Bromley's mean activity coefficient of hydrogen chloride (AIChE J. 19 (1973) 313, B 0.1433) at an ionic strength, 25 °C. */
    private static double bromley(double ionic) {
        double s = Math.sqrt(ionic), d = 1 + 1.5 * ionic;
        return Math.pow(10, -.511 * s / (1 + s) + (.06 + .6 * .1433) * ionic / (d * d) + .1433 * ionic);
    }

    /** Over a film of water the gas holds the acid's fugacity, and its ions go as one over their activity coefficient, which swings. */
    @Test void aFilmOfWaterUnderHydrogenChlorideConverges() {
        int most = 0;
        for (double celsius : new double[] {0, 25, 60, 100, 150}) for (double m = .5; m <= 12; m += .5) for (double gas : new double[] {.1, 1, 10, 1e3, 1e6}) {
            double[] totals = new double[MASTERS], capacities = new double[MASTERS];
            Arrays.fill(capacities, AqueousLaw.IN_WATER);
            totals[HCL] = m;
            // gas mol of the acid outside the water for each in it.
            capacities[HCL] = gas * m / solve(PLAN, celsius + 273.15, totals, null, 0, 0).masterActivity(HCL);
            totals[HCL] = m * (1 + gas);
            var s = solve(PLAN, celsius + 273.15, totals, capacities, 0, 0);
            String at = celsius + " °C, " + m + " mol/kg, " + gas + " outside";
            assertTrue(s.converged, at);
            near(m, s.tagged(HCL), 1e-9, at);
            most = Math.max(most, s.passes);
        }
        System.out.println("AQUEOUS hydrogen chloride over a film of water, to 12 mol/kg: at most " + most + " passes");
        assertTrue(most < 100, "passes " + most);
    }

    // ---- The solve itself.

    @Test void whatASolveCosts() {
        var text = new StringBuilder();
        double[][] waters = {totals(7, 0, 0, 0, 2.5, .3), totals(0, 0, 0, .3, 0, .2), totals(0, 0, 0, .3, .05, .2), totals(0, 0, 7, .1, .7, .7), totals(2, 2, 0, .5, 2, 1)};
        String[] names = {"one amine", "sour water", "sour water with carbon dioxide", "MDEA with ammonia", "three bases"};
        for (int w = 0; w < waters.length; w++) {
            int evaluations = 0, passes = 0, steps = 0, count = 0;
            for (double celsius = 40; celsius <= 120; celsius += 10, count++) {
                var s = solve(PLAN, celsius + 273.15, waters[w], null, 0, 0);
                evaluations += s.evaluations; passes += s.passes; steps += s.innerSteps;
            }
            text.append(String.format(Locale.ROOT, "%n  %s: %.0f balances, %.0f passes, %.0f inner steps", names[w], (double) evaluations / count, (double) passes / count, (double) steps / count));
            assertTrue(evaluations < 200 * count, names[w]);
        }
        System.out.println("AQUEOUS cost a solve:" + text);
    }

    @Test void aStateForgetsWhatItHeldAndASolveAllocatesNothing() {
        var used = new AqueousState();
        double[] first = totals(2, 2, 1, .5, 2, 1), second = totals(0, 0, 0, .3, 0, .2);
        AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        AqueousLaw.solve(PLAN, 313.15, second, null, 0, 0, used);
        var fresh = solve(PLAN, 313.15, second, null, 0, 0);
        assertArrayEquals(fresh.molality, used.molality);
        assertArrayEquals(fresh.bound, used.bound);
        assertArrayEquals(fresh.pressure, used.pressure);
        assertEquals(fresh.pH, used.pH);
        assertEquals(fresh.evaluations, used.evaluations);

        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 50; i++) AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 100; i++) AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        long bytes = threads.getCurrentThreadAllocatedBytes() - before;
        assertTrue(bytes < 1000, "bytes in 100 solves: " + bytes);
    }

    @Test void aBadInputIsRefusedAndAnOddOneIsNot() {
        for (double bad : new double[] {-1e-9, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 313.15, totals(1, 0, 0, 0, bad, 0), null, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 313.15, totals(1, 0, 0, 0, 0, 0), null, bad, 0));
        }
        assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 0, totals(1, 0, 0, 0, 0, 0), null, 0, 0));
        var pure = solve(PLAN, 298.15, new double[MASTERS], null, 0, 0);
        assertTrue(pure.converged && !pure.outsideRange);
        assertEquals(7, pure.pH, .01);
        // A model's range is its set's, and only of a master the water holds; a constant's own printed one is not read.
        assertFalse(solve(PLAN, 420, totals(0, 0, 0, .3, 0, .2), null, 0, 0).outsideRange);
        assertTrue(solve(PLAN, 424, totals(0, 0, 0, .3, 0, .2), null, 0, 0).outsideRange, "ammonia's set ends at 150 °C");
        assertFalse(solve(PLAN, 440, totals(0, 0, 0, 0, 0, .2), null, 0, 0).outsideRange);
        assertFalse(solve(PLAN, 420, totals(5, 0, 0, 0, 1, 0), null, 0, 0).outsideRange);
        assertTrue(solve(PLAN, 440, totals(5, 0, 0, 0, 1, 0), null, 0, 0).outsideRange);
        assertTrue(solve(PLAN, 272, totals(0, 0, 4, 0, 1, 0), null, 0, 0).outsideRange);
        // An ion above the molality its pair terms hold to: the ion's, not the acid's total.
        double[] acid = new double[MASTERS], gas = new double[MASTERS];
        acid[HCL] = 2.9; assertFalse(solve(PLAN, 298.15, acid, null, 0, 0).outsideRange);
        acid[HCL] = 3.1; assertTrue(solve(PLAN, 298.15, acid, null, 0, 0).outsideRange);
        Arrays.fill(gas, AqueousLaw.IN_WATER); gas[HCL] = 1e9; acid[HCL] = 100;
        assertFalse(solve(PLAN, 298.15, acid, gas, 0, 0).outsideRange, "a dry gas over little water");
        // A balance outside the hydrogen ion's bracket is no answer.
        assertFalse(solve(PLAN, 273.15, new double[MASTERS], null, 0, 5000).converged);
        assertTrue(solve(PLAN, 313.15, totals(9.1, 0, 0, 0, 1, 0), null, 0, 0).outsideRange, "above the pair terms' cap");
        assertFalse(solve(PLAN, 313.15, totals(8.9, 0, 0, 0, 1, 0), null, 0, 0).outsideRange);
    }

    // ---- 5. What the tests of the two laws before it held by name.

    /**
     * Every species of three of {@link #POINTS}' states, mol/kg, as the script prints them: a sour water at 95 °C with carbon dioxide (0.3 of ammonia, 0.2 of hydrogen
     * sulfide, 0.05), a methyldiethanolamine with ammonia and a strong acid's anion at 115 °C, and two amines with ammonia at 100 °C.
     */
    @Test void everySpeciesIsTheScripts() {
        Object[][] states = {
                {new double[] {95, 0, 0, 0, .3, .05, .2, 0, 0}, "ammonium", 0.2209611152490818, "ammonia_carbamate", 0.0016406085449529228, "bicarbonate", 0.04403926629862741, "carbonate", 0.00017248628075612642,
                        "bisulfide", 0.17492349166947363, "hydrogen_ion", 7.193938891591763e-8, "hydroxide", 0.000012848113904336031},
                {new double[] {115, 0, 0, 6.86601, .5, 2, 1, .1, 0}, "methyldiethanolamine_protonated", 2.622087103912378, "ammonium", 0.3260715782663095, "ammonia_carbamate", 0.04924610106647534, "bicarbonate", 1.848096513683064,
                        "carbonate", 0.0012603480165619889, "bisulfide", 0.9482689640715052, "hydrogen_ion", 1.0621521265476388e-7, "hydroxide", 0.000026513539734250174},
                {new double[] {100, 2, 2, 0, .5, 2, 1, 0, 0}, "monoethanolamine_protonated", 1.2690103826111714, "monoethanolamine_carbamate", 0.579239922209138, "diethanolamine_protonated", 1.0788520223306133,
                        "diethanolamine_carbamate", 0.5470990682571222, "ammonium", 0.4082448286580841, "ammonia_carbamate", 0.024048627231046248, "bicarbonate", 0.7447774006115467, "carbonate", 0.003512874168775607,
                        "bisulfide", 0.8539035155202399, "hydrogen_ion", 1.3095731048807863e-7, "hydroxide", 0.000013082390534609696}};
        for (var at : states) {
            var state = point((double[]) at[0]);
            assertTrue(state.converged && !state.outsideRange);
            for (int i = 1; i < at.length; i += 2) near((double) at[i + 1], held(state, (String) at[i]), 1e-8, at[i] + " at " + Arrays.toString((double[]) at[0]));
        }
    }

    /** Outside 0 to 150 °C the law goes on and says so: no step at the edge. */
    @Test void outsideItsTemperaturesTheLawGoesOnAndSaysSo() {
        double[] totals = totals(0, 0, 4, .3, .5, 1);
        for (double edge : new double[] {273.15, 423.15}) {
            double out = edge > 300 ? 1 : -1;
            var inside = solve(PLAN, edge - .001 * out, totals, null, 0, 0);
            var outside = solve(PLAN, edge + .001 * out, totals, null, 0, 0);
            var far = solve(PLAN, edge + 20 * out, totals, null, 0, 0);
            assertFalse(inside.outsideRange);
            assertTrue(outside.outsideRange && far.outsideRange && outside.converged && far.converged);
            for (int m : new int[] {NH3, CO2, H2S}) {
                near(inside.pressure(m), outside.pressure(m), 3e-4, PLAN.master(m) + " at " + edge);
                assertTrue(out * (far.pressure(m) - outside.pressure(m)) > 0, PLAN.master(m) + " beyond " + edge);
            }
        }
    }

    /** An ion that does not react is a solute as any other: 2 mol/kg of caustic leave water an activity of 0.933, and as much chloride counts alike as an acid's or as a charge. */
    @Test void strongIonsTakeTheirShareOfTheWatersActivity() {
        assertEquals(1 / (1 + 4 * .01801528), solve(PLAN, 298.15, new double[MASTERS], null, 0, 2).waterActivity, 2e-5);
        double[] acid = new double[MASTERS];
        acid[HCL] = 1;
        near(solve(PLAN, 298.15, acid, null, 0, 1).waterActivity, solve(PLAN, 298.15, new double[MASTERS], null, 1, 1).waterActivity, 1e-6, "neutral salt");
    }

    /** A strong acid's anion alone drives the hydrogen sulfide out of a sour water and holds its ammonia; caustic's cation alone does the reverse. */
    @Test void aStrongAnionDrivesTheSulfideOutAndACationTheAmmonia() {
        double[] totals = totals(0, 0, 0, .3, 0, .2);
        for (double kelvin : new double[] {313.15, 388.15}) {
            var none = solve(PLAN, kelvin, totals, null, 0, 0);
            double sulfide = none.pressure(H2S), ammonia = none.pressure(NH3), pH = none.pH;
            for (double ion : new double[] {.05, .1, .25}) {
                var anion = solve(PLAN, kelvin, totals, null, ion, 0);
                assertTrue(anion.pressure(H2S) > sulfide && anion.pressure(NH3) < ammonia && anion.pH < pH, "anion " + ion);
                sulfide = anion.pressure(H2S);
                ammonia = anion.pressure(NH3);
                pH = anion.pH;
            }
            sulfide = none.pressure(H2S);
            ammonia = none.pressure(NH3);
            pH = none.pH;
            for (double ion : new double[] {.05, .1, .25}) {
                var cation = solve(PLAN, kelvin, totals, null, 0, ion);
                assertTrue(cation.pressure(H2S) < sulfide && cation.pressure(NH3) > ammonia && cation.pH > pH, "cation " + ion);
                sulfide = cation.pressure(H2S);
                ammonia = cation.pressure(NH3);
                pH = cation.pH;
            }
        }
    }

    // ---- Sulfur dioxide (package W): totals of sulfur dioxide, ammonia, methyldiethanolamine and hydrogen sulfide.

    private static final AqueousPlan SULFITE = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of("SulfurDioxide", "Ammonia", "Methyldiethanolamine", "HydrogenSulfide",
            "MethyldiethanolamineHydrogenSulfide", "Water"), List.of("ammonium", "bisulfide", "bisulfite"));

    private static AqueousState sulfite(double celsius, double... totals) { return solve(SULFITE, celsius + 273.15, totals, null, 0, 0); }
    private static double of(AqueousState state, String species) { return state.molality(SULFITE.speciesOf(species)); }

    /**
     * Its constants beside other sources than their own (Edwards and others, 1978): Henry's of Sander's compilation, 1.218e-2 mol/(m3 Pa), and the first ionisation of
     * Maahs's review, 0.0132 mol/kg, which the sign the table prints misses by 70 times.
     */
    @Test void sulfurDioxidesConstantsAreTheMeasuredOnes() {
        var records = AqueousPlanTest.RECORDS.constants();
        near(997.05 / 1.218e-2, records.get("sulfur_dioxide_henry").at(298.15), .03, "Henry's constant");
        var acid = records.get("sulfurous_acid");
        near(.0132, acid.at(298.15), .02, "the first ionisation at 25 C");
        near(.0232, acid.at(273.15), .01, "at 0 C");
        near(.0076, acid.at(323.15), .01, "at 50 C");
        near(1.02e-7, records.get("bisulfite_acid").at(350), 1e-12, "the second, one value");
    }

    /** Alone in water: mol/kg, C; the share that is ions, its pressure in mmHg and the pH, of the script beside the plan. */
    @Test void sulfurDioxideAloneIsAnAcid() {
        double[][] rows = {{.1561, 20, .306, 56.1, 1.40}, {.0780, 20, .394, 24.5, 1.58}, {.0156, 20, .641, 2.9, 2.04}, {.0031, 20, .859, .2, 2.60}, {.1561, 30, .275, 81.8, 1.44}, {.1561, 50, .224, 156.3, 1.52}};
        for (double[] row : rows) {
            var state = sulfite(row[1], row[0], 0, 0, 0);
            double share = state.tagged(0) / row[0], pressure = state.pressure(0) / 133.322;
            System.out.printf(Locale.ROOT, "SO2 %.4f mol/kg at %.0f C: ions %.4f (%.3f), %.3f mmHg (%.1f), pH %.3f (%.2f)%n", row[0], row[1], share, row[2], pressure, row[3], state.pH, row[4]);
            assertEquals(row[2], share, .02);
            // The table prints its smallest pressure to one digit.
            assertEquals(row[3], pressure, Math.max(.06 * row[3], .05));
            assertEquals(row[4], state.pH, .05);
        }
    }

    /**
     * Ammonia holds it: a mole a mole as bisulfite, two moles as sulfite, whose water gives nearly none of it back. A water of bisulfite has
     * {@code a_H = sqrt(K1 K2 / gamma of sulfite)}, so pH = (pK1 + pK2)/2 + log10(gamma)/2: 4.44 less 0.41 for an ion of charge 2 at 1 mol/kg.
     */
    @Test void ammoniaHoldsSulfurDioxide() {
        var one = sulfite(25, 1, 1, 0, 0);
        System.out.printf(Locale.ROOT, "SO2 1, ammonia 1 mol/kg: pH %.3f, bisulfite %.4f, sulfite %.4f, %.3f Pa%n", one.pH, of(one, "bisulfite"), of(one, "sulfite"), one.pressure(0));
        assertTrue(one.pH > 3.9 && one.pH < 4.2, "pH " + one.pH);
        assertTrue(of(one, "bisulfite") > .9);
        for (double total : new double[] {.1561, 1}) {
            var two = sulfite(25, total, 2 * total, 0, 0);
            var alone = sulfite(25, total, 0, 0, 0);
            System.out.printf(Locale.ROOT, "SO2 %.4f, ammonia twice: pH %.3f, bisulfite %.4f, sulfite %.4f, %.3g Pa for %.4g alone%n", total, two.pH, of(two, "bisulfite"), of(two, "sulfite"), two.pressure(0), alone.pressure(0));
            assertTrue(of(two, "sulfite") > of(two, "bisulfite"));
            assertTrue(two.pressure(0) < 1e-3 * alone.pressure(0));
        }
    }

    /** It takes an amine's proton for good: the amine has less left for hydrogen sulfide, whose pressure rises, and no compound of the two is kept. */
    @Test void sulfurDioxideTakesTheAminesRoom() {
        var clean = sulfite(40, 0, 0, 4, .4);
        var fouled = sulfite(40, .2, 0, 4, .4);
        System.out.printf(Locale.ROOT, "SO2 0.2 in 4 mol/kg of MDEA: hydrogen sulfide %.1f to %.1f Pa, free share %.3g%n", clean.pressure(3), fouled.pressure(3), fouled.molecule(0) / .2);
        assertTrue(fouled.pressure(3) > 1.1 * clean.pressure(3));
        assertTrue(fouled.tagged(0) > .999 * .2);
        assertEquals(-1, SULFITE.bound(0, 2));
        assertEquals(0, fouled.bound(0, 2));
        assertFalse(SULFITE.lacks(new double[] {.2, 0, 4, .4}, 2));
    }

    // ---- The mercaptans (package W).

    /** Tsonopoulos, Coulson and Inman 1976, Table I: ethyl mercaptan's measured pKa; methyl's is 0.2465 lower at each, by their one constant. */
    @Test void theMercaptansIoniseAsMeasured() {
        var records = AqueousPlanTest.RECORDS.constants();
        double[][] measured = {{25, 10.61}, {50, 10.215}, {75, 10.04}, {100, 9.84}, {125, 9.695}, {150, 9.55}};
        for (double[] row : measured) {
            double ethyl = -Math.log10(records.get("ethyl_mercaptan_acid").at(row[0] + 273.15)), methyl = -Math.log10(records.get("methyl_mercaptan_acid").at(row[0] + 273.15));
            assertEquals(row[1], ethyl, .06, row[0] + " C");
            assertEquals(.2465, ethyl - methyl, 1e-4, row[0] + " C");
        }
    }

    /** Alone in water nearly none ionises; caustic holds it, and gives it back where it is hot: a caustic wash is regenerated with steam. */
    @Test void causticHoldsAMercaptan() {
        for (String id : List.of("MethylMercaptan", "EthylMercaptan")) {
            var plan = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of(id, "Water"), List.of("ethyl_mercaptide", "methyl_mercaptide"));
            assertFalse(plan.ionises(0), id);
            var alone = solve(plan, 298.15, new double[] {.01}, null, 0, 0);
            var cold = solve(plan, 298.15, new double[] {.01}, null, 0, .02);
            var hot = solve(plan, 333.15, new double[] {.01}, null, 0, .02);
            System.out.printf(Locale.ROOT, "%s 0.01 mol/kg: alone %.3g ions, %.1f Pa; with caustic 0.02 at 25 C %.4f ions, %.2f Pa, at 60 C %.4f ions, %.1f Pa%n", id,
                    alone.tagged(0) / .01, alone.pressure(0), cold.tagged(0) / .01, cold.pressure(0), hot.tagged(0) / .01, hot.pressure(0));
            assertTrue(alone.tagged(0) < 1e-4 * .01);
            assertTrue(hot.pressure(0) > 5 * cold.pressure(0));
            if (!id.equals("MethylMercaptan")) continue;
            near(2624, alone.pressure(0), .01, "over water");
            assertTrue(cold.tagged(0) > .95 * .01 && cold.pressure(0) < 80);
        }
    }
}

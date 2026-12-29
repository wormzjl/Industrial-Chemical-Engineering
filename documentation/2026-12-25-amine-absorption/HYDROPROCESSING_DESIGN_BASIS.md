# Design basis of the hydroprocessing units: real practice, with sources

2026-12-29. Step 0 of [HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), the literature part. Nothing is sized or built here.

**Marks.** *Read*: the figure stands in a source opened for this document (S1 to S26 and V1, section 4). *Computed*: arithmetic from read figures. *Judgement*:
no source gives it; open to veto. No figure from memory is used. Conversions: 1 scf/bbl = 0.1685 Nm³/m³; barg is over atmosphere, "bar" is absolute.
As built: the brief, the sheets and the constants of `HydroUnit`, `HydroResidueUnit`, `HydroCrackerUnit`. HDS diesel = U-300, residue = U-400, cracker = U-500.

## 1. The table

| Item | As built | Real practice (range; typical) | Source | Read? |
|---|---|---|---|---|
| **1** Safety valve's set | vent 0.5 bar over the working pressure (46.5 / 47 bar) | At the vessel's allowable pressure; working pressure at most 90 % of it, so the set is 11 % or more over working (gauge) | S1 | read; 11 % computed |
| Leak before lifting | – | A spring valve starts to leak at 92 to 95 % of its set | S1 | read |
| Where the loop's valve stands | on the separator | On the high-pressure separator. Reactor and exchangers are designed higher, by the loop's drop | S2 | read |
| Loop pressure control | purge holds it from above, make-up is a flow program with a trim | A pressure controller (on the cold separator) works the make-up hydrogen | S3, S4 | read |
| Purge | on pressure | A bleed for purity; none needed where an amine scrubber cleans the gas. "On flow": not found | S3, S5 | read |
| **2** Bed temperature, diesel | inlet 335 °C, rise 9 K | 330 to 390 °C; beds of a running plant 335 to 355 °C | S6, S7 | read |
| Bed temperature, residue | heater 306 °C, beds up to 420 °C | 350 to 425 °C; reactor inlet 360 °C at start of run, 420 °C at end; preferred 343 to 399 °C | S6, S8, S9 | read |
| Bed temperature, cracker | heater 310 °C; R-502 340 °C | 340 to 425 °C mean. One unit, start / end of run: inlet 378 / 422, outlet 410 / 449, mean 398 / 438 °C. A zeolite second stage: 343 to 366 °C | S6, S10, S3 | read |
| Rise per bed, hydrotreating | 9 K (U-300), 52 K (U-400), 49 to 52 K (R-501) | 28 to 42 K design limit; over 55 K occurs, only after study. Pretreating bed of a cracker: 28 K | S11, S12 | read |
| Rise per bed, cracking catalyst | 8 K (R-502) | Limit 14 K (very active), 22 K (little zeolite), 28 K (amorphous); 22 K bed mean in one unit | S12, S3 | read |
| Rise per bed, measured | – | 34, 13, 16 K (treating beds), 18, 13, 13, 10 K (cracking beds) | S13 | read off a graph |
| High-temperature alarm | 420 °C | 416 °C, and 28 K over the point's normal value (zeolite second stage) | S3 | read |
| Oil stopped | 490 °C | Any point 14 K over its normal value | S3 | read |
| Depressuring | none | Any point 28 K over normal, or over 427 °C; elsewhere when a bed reaches the reactor's design temperature | S3, S14 | read |
| Reactor's design temperature | not stated | 454 °C (a cracker's reactor, 2.25Cr-1Mo); this steel is limited to some 450 °C by creep and hydrogen attack | S15, S16 | read |
| **3** Quench control | fixed share of the gas | One valve per bed on the inlet temperature of the bed under it | S3 | read |
| Quench share of the reactor gas | 13 % / 65 % / 55 and 12 % | 48 % in one running cracker with five beds; no general range found | S10 | computed from read flows |
| Quench reserve | the valves have it, the gas does not | Half of the quench's hydraulic capability held back; required on all cracking beds | S17 | read |
| **4** Residue: space velocity | 0.47 /h | 0.15 to 1 /h; 0.32 in a commercial-size example, 0.33 in its laboratory test; 0.12 to 0.14 vacuum residue pilot | S6, S18, S19 | read |
| Residue: reactors, beds | 1 vessel, 4 beds, 21 m | 2 or 3 reactors in series; two running units have 4 and 6; five in a licensor's scheme (3 of them one bed each) | S6, S20, S9 | read |
| Residue: gas to oil | 830 Nm³/m³ | 674 to 1,011 preferred; 599 and 1,000 in examples; 300 in an older table | S9, S18, S19, S6 | read |
| Residue: pressure | 138 bar separator, 150 bar reactor | 138 to 207 barg preferred; 150 to 200 bar; 158 barg in the commercial-size example | S9, S20, S18 | read |
| Residue: product section | steam flash drum | Hydrogen sulfide stripper, then an atmospheric fractionator (often a vacuum column after it) | S8, S9, S6 | read |
| **5** Cracker: between the stages | flash at 2 bar, all oil pumped again | First stage's oil goes through the product fractionator; its bottoms feed the second stage | S21, S22 | read |
| Cracker: gas loop | two | One is real practice: both effluents to one high-pressure separation, one recycle compressor. Two loops occur | S22, S3 | read |
| Cracker: conversion | 45 to 70 % one pass | First stage about 50 %; overall 95 to 98 % | S6, S21 | read |
| Cracker: oil to the second stage | all of the first stage's oil | 0.5 to 2 times the fresh feed; 1.0 in the example | S22 | read |
| Cracker: unconverted oil bleed | 11.7 of 26.4 kg/s, 44 % | 2 to 3 % of the fresh feed; 0 to 5 % in patents, 2 % in examples | S6, S22, S23 | read |
| Cracker: pressure, space velocity, gas | 131 / 142 bar; 0.79 and 1.5 /h; 930 and 1,430 Nm³/m³ | 100 to 200 barg; 0.5 to 2 /h; 650 to 1,700 (another table: 1,000 to 2,000) | S6, S21 | read |
| **6** Diesel: pressure | 50 bar | 40 to 70 barg; 41 to 52 barg straight run, 62 to 90 barg with half cracked stock | S6, S5 | read |
| Diesel: space velocity | 2.0 /h | 1 to 4 /h; 1.67 in a plant-size model | S6, S7 | read |
| Diesel: gas to oil | 240 Nm³/m³ | 169 to 337 straight run, 421 to 590 half cracked; 400 to 1,100 "heavy diesel" | S5, S7 | read |
| Diesel: rise in the bed | 9 K | 14 K between the first and last measured level of a plant; design limit as item 2 | S7, S11 | read |
| **7** Charge heater | oil alone | Oil and hydrogen mixed, then heated together: usual for diesel, also residue. Oil heated by exchange with hydrogen heated apart: also real | S24, S9, S3 | read |
| Compressors | piston, all | Recycle: centrifugal. Make-up piston: only a maker's brochure, which offers pistons for both | S2, S5b, V1 | read |
| Cracker's fractionator | draws without strippers | Kerosene and diesel side cuts with a side-cut stripper; also a second, mild-vacuum column for diesel | S25, S6 | read |

## 2. What the sources say

**Item 1.** S1 draws the pressure vessel code's scheme: valve set at the allowable pressure, usual highest working pressure 90 % of it; the margin depends on
the valve and on how well the process holds its pressure. S2 (an operator) names the valve on the high-pressure separator and takes the loop's largest
allowed drop as the reactor's design pressure less that valve's set. No source gives a figure special to hydroprocessing. S3 read as built and S4 (a patent)
agree that make-up hydrogen holds the loop's pressure. S5 states the purge as a bleed that sets the gas's purity.

**Item 2.** The sources disagree on the highest bed temperature because they speak of different catalysts. S3's 427 °C is the operator's limit for an active
zeolite second stage that runs at 343 to 366 °C; S10's unit is run up to 449 °C at its outlet at end of run, 5 K under the 454 °C of S15 (another reactor).
S17 gives the reason for 427 °C (800 °F) in a hydrotreater: below it a stopped feed or heater ends the excursion, above it cracking runs away. S14 is a
panel: automatic depressuring, on the rate of rise or at the reactor's design temperature, is their best practice for crackers.
The plan's "15 to 30 K a bed" is right for cracking beds and pretreating beds; for plain hydrotreating beds the design guide goes to 42 K.
The plan's "designed for some 450 to 480 °C": 450 and 454 °C are read, 480 °C is not.

**Item 3.** S3's quench is controlled as the plan says, and its valve alarmed at 50 % open (75 % on one bed). S17 warns that valve opening is not capacity.
**The plan's "quench the smaller part of the gas" is only just borne out:** S10's plant gives 308,000 Nm³/h to the first bed and 281,000 Nm³/h to the four quenches (its
calibrated case; the first figure is headed "quench to bed 1", read here as the gas to the reactor's top). A patent on heavy oil (S26) removes 94 of a
total rise of 117 K by quench, with 388 Nm³/m³ of gas at 82 °C. So 55 % is a little above the one plant found, 65 % well above, and neither has the reserve of S17.

**Item 4.** S6's 0.15 to 1 /h spans everything; the one commercial-size atmospheric residue case (S18) stands at 0.32 /h, 404 °C mean and 158 barg. The plan's 0.2 to
0.3 /h is therefore the right side of the range, and 0.47 /h is inside it but light. S20 describes the vessels after the guard reactors: two beds each with
one hydrogen quench between them. S20's table also prints a space velocity of 2 to 4 /h; it stands against every other source and is not used. S8 and S9
both strip first and fractionate after; S8 makes a cut under 350 °C, S6 lists naphtha, kerosene and gas oil. A stripper alone was not found for residue.

**Item 5.** S21 calls the scheme with the fractionator between the stages the most common of one licensor's; a second (a refinery in Kuwait) sends most of the bottoms round
to the second stage for 95 % conversion. S22's comparative example (the known practice there) is the owner's ruling exactly: the second stage's effluent joins the first
stage's at the high-pressure separation, one compressor recycles the gas, and the second reactor's oil flow equals the fresh feed. U-500 as built resembles S3's unit,
first started in 1963: its own second gas loop, and a first stage that only treats.
The bleed exists to carry heavy polynuclear aromatics out of the recycle; its size follows from their formation (S6, S22, S23).

**Item 6.** U-300 stands inside every range for straight-run diesel. The gas ratio is the one point of dispute: S5 gives 169 to 337 for straight run, S7's table 400 to 1,100.
S5 also asks for 4 to 5 times the hydrogen consumed for very low sulfur diesel.

**Item 7.** S24 and S9 heat oil and hydrogen in one coil. S3 mixes hydrogen into the oil before the exchangers and heats only the rest of the hydrogen in its
furnaces, so U-500's hydrogen heater H-502 has a real model. S2 and S5b speak of the recycle machine's surge, so of a centrifugal one.

## 3. Design values to use

Pressures: set = 1 + (working − 1) / 0.90 in bar, computed by S1's rule; rounded up.

| Unit | Value | Tie |
|---|---|---|
| U-300 | Safety valve on D-301 at **52.5 bar** for a working pressure of 47 bar | S1, S2 |
| U-400 | Safety valve on D-402 at **153.5 bar** for 138 bar | S1, S2 |
| U-500 | One separator, one valve: **145.5 bar** for 131 bar, or **158 bar** if the common loop works at 142 bar | S1, S2 |
| all | Reactor and exchangers designed for the valve's set plus the drop from them to the separator: about 59.5 bar (U-300, drop 7 bar), 167.5 bar (U-400, drop 14 bar) | S2; computed from the loop's sets |
| all | Make-up valve on the cold separator's pressure; purge set for purity, not for pressure. A vent, if kept, at most at 0.92 of the valve's set (gauge): 48, 141 and 134 bar (145 bar for a 142 bar loop) | S3, S4, S1 |
| all | Reactor's design temperature **454 °C**. No limit of the controls stands above it: 490 °C goes | S15, S16 |
| U-300, R-501 | Alarm 416 °C; oil stopped at **427 °C** or 28 K over the bed's normal outlet | S3, S17; use on a treating reactor is judgement |
| R-502 | Alarm 416 °C or 28 K over normal; oil stopped at **14 K over normal**, at the latest at 427 °C | S3 |
| U-400 | Alarm **425 °C**, the top of the working range. Oil stopped at **440 °C**, 14 K under the design temperature | S6, S15; 440 is judgement |
| all | If depressuring is ever built: 6.9 bar/min, with 20.7 bar/min behind it, at 28 K over normal or 427 °C | S3 |
| treating beds | Rise at most **28 K** as the aim, **42 K** as the limit (U-300, U-400); 28 K in R-501 | S11, S12 |
| U-400 | Since section 7: at rest no bed rises more than **25 K**, the first (metals) beds 10 to 15 K, **70 to 110 K over all beds**; 42 K stays the limit | R1; the upper sum computed from R3's hydrogen |
| R-502 | Rise at most **22 K** (14 K if the catalyst counts as very active); 8 K today is good | S12 |
| all | Each quench valve on its bed's inlet temperature. Quench at most **half of the reactor's gas** in normal running, and at most half of what valve and compressor can give | S3, S10, S17 |
| U-400 | Space velocity **0.32 /h**: 388 m³ of catalyst against today's 264 | S18; computed |
| U-400 | **At least two vessels in series and six beds**: the smaller running unit has four vessels, two with one bed and two with two | S6, S20 |
| U-400 | Pressure 138 bar is at the low edge; 150 to 160 bar is the middle of practice. Gas ratio 830 Nm³/m³ is right; raise it only for quench | S9, S18, S20 |
| U-400 | Inlet of the first bed 360 °C fresh, up to 420 °C coked | S8 |
| U-400 | Product section: **stripper, then an atmospheric fractionator** with naphtha and gas oil over desulfurized residue | S6, S8, S9 |
| U-500 | Both stages' oil to one low-pressure section and T-501; T-501's bottoms to R-502; **both effluents to one cold high-pressure separation, one recycle compressor** | S21, S22; owner's ruling |
| U-500 | Bleed **2.5 % of the fresh feed, 0.66 kg/s** (0.53 to 0.79) | S6 |
| U-500 | Oil to R-502 = (1 − x1 − b) / x2 of the fresh feed (x1, x2 the conversion per pass, b the bleed). x1 = x2 = 0.5 gives 0.95, 25 kg/s; x1 = 0.2 gives 1.55, 41 kg/s. Keep it between 0.5 and 2 | S6, S22; computed |
| U-300 | Pressure, space velocity, gas ratio and rise stay | S5, S6, S7 |

Open for the sizing: R-501 holds treating catalyst only. If it converts much less than half, R-502 and P-502 grow as the last formula says, or R-501 gets a cracking bed. Minor points: heating oil and hydrogen apart may stay (S3). Centrifugal recycle machines and side strippers on T-501 are real practice; neither changes a balance much (judgement).

## 4. Sources

"Open" means the full text or the cited page opened without a login. **Only S7's licence (CC BY 4.0) was read**; before anything but a figure is taken from another, read its terms.

- S1 D. A. Crowl, S. A. Tipler, "Sizing Pressure-Relief Devices", Chemical Engineering Progress, October 2013. https://www.aiche.org/sites/default/files/cep/20131068.pdf – open
- S2 AFPM Q&A, 2011, question 1 (pressure drop of the reactor circuit). https://afpm.org/print/pdf/node/42728 – open
- S3 US EPA, Chemical Accident Investigation Report, EPA 550-R-98-009, 1998 (a hydrocracker in Martinez, California): sections 1.2.2 to 1.2.6, 3.3.2.5, 3.3.3. https://archive.epa.gov/emergencies/docs/chem/web/pdf/tosco.pdf – open, US government report
- S4 US patent 9,617,484 B2, hydrotreating of hydrocarbons. https://patents.google.com/patent/US9617484B2/en – open
- S5 AFPM Q&A, 2013, question 40 (hydrogen partial pressure by feed). https://afpm.org/print/pdf/node/43555 – open. S5b: AFPM Q&A, 2011, question 5 (recycle compressor drives). https://www.afpm.org/print/pdf/node/42732 – open
- S6 European Commission, Joint Research Centre, Best Available Techniques Reference Document for the Refining of Mineral Oil and Gas, EUR 27140 EN, 2015, section 2.13, tables 2.8 and 2.9 (their figures from a 1997 handbook). https://aida.ineris.fr/sites/default/files/documents-bref/REF_BREF_2015.pdf – open
- S7 L. E. Petraş and others, "Monitored and Predicted Data for a Diesel Fuel Hydrotreating Reactor", Materials 18 (2025) 2481. https://doi.org/10.3390/ma18112481 – open, CC BY 4.0
- S8 US patent 10,597,591 B2, residue conversion with guard beds and fixed beds; its state-of-the-art example. https://patents.google.com/patent/US10597591B2/en – open
- S9 US patent 10,253,272 B2, hydrotreating a residue stream. https://patents.google.com/patent/US10253272B2/en – open
- S10 M. S. El-Sawy and others, "Simulation VGO and waste lubricating/cooking oil co-hydroprocessing", PTQ Q4 2023, tables 1 and 2 (plant and calibrated model). https://ptqmagazines.digitalrefining.com/view/993331115/74/ and /76/ – open
- S11 AFPM Q&A, 2014, question 28 (temperature rise in hydrotreating beds). https://afpm.org/print/pdf/node/42499 – open
- S12 Digital Refining Q&A, January 2025, second answer (rise limits by catalyst, "medium values" from the literature). https://www.digitalrefining.com/qanda/374 – open, an engineer's answer
- S13 W. Song and others, "A New Lumped Kinetic Model of an Industrial Hydrocracking Process" (14.5 MPa, 3 treating and 4 cracking beds), Chemical Engineering Transactions 61 (2017). https://doi.org/10.3303/CET1761110 – open
- S14 AFPM Q&A, 2017, question 20 (temperature excursions). https://afpm.org/print/pdf/node/41162 – open
- S15 Smith, Schaser, "Understanding Operating Limits on Reactor Internals", 2024. https://e2g.com/industry-insights-ar/understanding-operating-limits-on-reactor-internals/ – open, an engineering company
- S16 European Commission, CORDIS, project BRPR960179, "Prediction of pressure vessel integrity in creep hydrogen service", 1996 to 2000. https://cordis.europa.eu/project/id/BRPR960179/de – open
- S17 AFPM Q&A, 2018, question 11 (quench reserve). https://afpm.org/print/pdf/node/41065 – open
- S18 US patent 5,841,678, modelling of a residue hydrotreating reactor; its example case. https://patents.google.com/patent/US5841678A/en – open
- S19 US patent 6,306,287 B1, residue hydrotreatment in permutable reactors; pilot example. https://patents.google.com/patent/US6306287B1/en – open
- S20 F. Fitas and others, "Benchmarking of internal modelling tools using industrial units follow up", extended abstract, Instituto Superior Técnico, Lisbon (year not noted). https://fenix.tecnico.ulisboa.pt/downloadFile/1689244997259541/Extended-Abstract-Francisco%20Fitas.pdf – open
- S21 US EPA, "Supplemental Information Regarding Petroleum Hydroprocessing Units", June 2001, section 5, table 5-1. https://archive.epa.gov/epawaste/hazard/web/pdf/bd-hp.pdf – open, US government report
- S22 US patent 10,752,848 B2, two-stage hydrocracking with a hydrotreatment; comparative example. https://patents.google.com/patent/US10752848B2/en – open
- S23 US patent 11,597,884 B2, two-stage hydrocracking with a hydrogenation stage. https://patents.google.com/patent/US11597884B2/en – open
- S24 E. Palmer, S. Polcar, A. Wong, "Clean diesel hydrotreating", 2009. https://www.digitalrefining.com/article/1000587/167 – open
- S25 US patent 11,572,515 B2, hydrocracking a hydrocarbon stream. https://patents.google.com/patent/US11572515B2/en – open
- S26 US patent 5,648,051, quenching in hydroprocessing. https://patents.google.com/patent/US5648051A/en – open
- V1 **Vendor marketing**, last resort: a compressor maker's refinery brochure. https://www.burckhardtcompression.com/fileadmin/uploads/burckhardt/documents/applications/reciprocating-compression-solution-for-refineries.pdf – open

How they were read: S1 to S3, S5, S6, S11, S13, S14, S17, S20 and S21 in their own text. The patents, S7, S10, S12, S15, S16 and S24 through a page reader; the passages behind S4, S8 (temperatures),
S9, S10, S12, S15, S22, S23, S25 and S26 were then checked in the page's own text. **S7, S16, S18, S19 and S24 have only the page reader's word.**

## 5. Not found

- **Quench share of the gas as a general range**, and any for residue or diesel: S10's plant and, since 2026-12-29, one vacuum gas oil unit (section 6). A general range and a residue or diesel unit are still not found.
- **Residue desulfurization: the rise per bed** is found since 2026-12-29 (section 7); **its alarm and shutdown set points are still not found.** Earlier note: S11's guide is for hydrotreating in general. Best: Lababidi and others, Chem. Eng. Technol. 21 (1998) 193, an atmospheric residue unit with four reactors in series, https://doi.org/10.1002/(SICI)1521-4125(199802)21:2<193::AID-CEAT193>3.0.CO;2-T (paywalled); Alvarez, Ancheyta, Appl. Catal. A 2008, https://doi.org/10.1016/j.apcata.2008.09.010 (paywalled).
- **A safety valve margin stated for a hydroprocessing loop**, and the purge on flow control. The relief standard itself (API 520 part 1) was not opened; it is sold.
- **Shutdown limits for a diesel hydrotreater**; start and end of run temperatures of a diesel unit.
- **Make-up compressors as pistons, in a source that is not a maker's.**
- **Conversion per pass of each stage in a running two-stage unit.** Best: Scherzer, Gruia, Hydrocracking Science and Technology, 1996, https://doi.org/10.1201/9781482233889 (a book, sold); Bhutani and others, Ind. Eng. Chem. Res. 2006, https://doi.org/10.1021/ie050423f (paywalled).
- Refused the automated reader, so not used; a person may be able to open them: Oil & Gas Journal, "Japanese refiner solves problems in resid desulfurization unit", https://www.ogj.com/home/article/17216412/ ; the same journal on an atmospheric residue unit of two trains, https://www.ogj.com/refining-processing/gas-processing/capacities/article/17213646/ .

## 6. Read after the search: Alvarez and Ancheyta 2008 (supplied by the owner, 2026-12-29)

S27. A. Alvarez, J. Ancheyta, "Simulation and analysis of different quenching alternatives for an industrial vacuum gasoil hydrotreater", Chem. Eng. Sci. 63 (2008) 662 to 673, https://doi.org/10.1016/j.ces.2007.10.007. Read whole, in its own text; the copy is in the main checkout, `research/2026-12-25-amine-absorption/papers/alvarez2008.pdf`. It is a model of one industrial unit, checked by its authors on pilot runs: its numbers are a model's, not a plant log's.

**The unit** (its page 663, from a design data book): one bed, 3.048 m inside, bed 8.534 m (62.3 m3, *computed*); feed at 380 C, 5.3 MPa, 2.66 /h, 356 std m3 of hydrogen per m3 of oil; the feed gas 81.63 % hydrogen, 3.06 % hydrogen sulfide, 15.31 % light gases; the oil a vacuum gas oil of 0.9221 g/cm3, 2.009 wt% of sulfur, 1,284 ppm of nitrogen, 41.9 wt% of aromatics, boiling 267 to 588 C.

| | Without quench | One hydrogen quench |
|---|---|---|
| Rise of the bed | nearly 20 K, to almost 400 C | 8 K allowed in the first part, then cooled back to 380 C; 8.1 K in the second |
| Sulfur removed | about 89 % | about 82 % |
| Quench gas | - | 7,714 std m3/h: 13 % of the feed gas (*computed*: 165.6 m3/h of oil, 58,970 std m3/h) |

**Where the quench stands** (its table 6; quench gas at 70 C, cooling back to the inlet temperature): at 0.1, 0.3, 0.5 and 0.7 of the bed 1,622, 4,896, 8,198 and 11,585 std m3/h: 2.8, 8.3, 13.9 and 19.6 % of the feed gas (*computed*). Quench gas at 120 C needs 18 % more. A quench near the inlet leaves the second part a large rise and more sulfur removed; one near the outlet costs seven times the gas.

**Heats of reaction it uses** (its table 3, from Tarhan 1983): desulfurization 251 kJ/mol, aromatics' saturation 255 kJ/mol, denitrogenation 64.85 kJ/mol. Activation energy of desulfurization 132 kJ/mol.

**What it says of other quench fluids:** oil, diesel and water as quench need 0.05, 0.05 and 0.01 m3 per m3 of feed; hydrogen is the usual one, it makes up the hydrogen used and thins the hydrogen sulfide.

**What it changes in section 3:** nothing. One quench of 13 % of the feed gas for 8 K stands far under the half of the gas a quench may take there. Two new checks follow from it:
- *The model's catalyst against this unit.* At its conditions (380 C, 53 bar, 2.66 /h, 356 std m3/m3, an oil of 2 wt% of sulfur) the mod's reactor should remove sulfur in the order of 89 % and rise in the order of 20 K. U-400's first sizing wants 290 to 315 C at the inlet, where the basis has 360 C: the model's catalyst may be more active than a real one. One simulator run at this unit's conditions says by how much.
- *The model's heat per mole of sulfur removed* against 251 kJ/mol.

**Lababidi and others 1998** (section 5): the file supplied on 2026-12-29 holds one page, the paper's last (page 200, notation and references). Not used; the residue unit's bed rise and limits are still not found.

## 7. A second search for the residue unit (2026-12-29, after the owner's "find something else")

A subagent's search of open sources, in place of the Lababidi paper. Its full report with every place in every source: `tmp/residue-basis-search/report.md` (scratch, not tracked); what follows is what the design uses. *Own text*: seen in the source's own text or figure. *Reader*: a page reader's word only. *Computed*: arithmetic on the source's numbers.

**Sources**
- R1 "Modeling and Simulation of Reaction and Fractionation Systems for the Industrial Residue Hydrotreating Process", Processes 8 (2020) 32, https://www.mdpi.com/2227-9717/8/1/32 (open). Plant data of a running unit, plotted.
- R2 US patent 3,562,800 (1971), asphaltene hydrodesulfurization with a hydrogen quench, https://patents.google.com/patent/US3562800A/en. Pilot data of its day; the scan loses digits.
- R3 US patent 10,266,779 (2019), fixed bed hydrotreatment with by-passable reactors, https://patents.google.com/patent/US10266779B2/en. Its example 1 is the known practice. Probably the licensor of S8: S8 and R3 count as one voice.
- R4 US patent 4,017,382 (1977), hydrodesulfurization with upstaged reactor zones, https://patents.google.com/patent/US4017382A/en. Reader only.
- R5, R6 two articles of one consultant on reactor runaways (2023), https://www.digitalrefining.com/article/1002911/ and https://www.digitalrefining.com/article/1002948/. Reader only; not on residue units; one voice.

| | Value | Source, how read |
|---|---|---|
| Rise per reactor, a running residue unit of four reactors with one bed each | 10 to 12 K, 11 to 13 K, 22 to 25 K, 22 to 24 K; **67 to 71 K in all** | R1 figure 13, own figure read by eye; sum computed |
| Rise in residue pilots | 9 to 19 K | R2, own text and reader |
| Cooling | recycle hydrogen between reactors and between beds | R1, R2, own text |
| Quench, a pilot of four beds | 492 Nm3/m3 beside 844 at the inlet: **37 % of all the reactor's gas** | R2 example 5, own text; share computed |
| Temperature | **360 C fresh, 420 C at the end of the run**, 390 C as the mean | R3 example 1, own text |
| Fresh catalyst, a pilot | inlet 353 C, mean 358 C | R2 example 6 |
| Space velocity | 0.17 /h (93 % of the sulfur, 11 months); 0.53 /h (about 76 %) | R3; R2 |
| Pressure | hydrogen 150 bar, total 140 to 200 bar; pilots 141 to 174 bar | R3; R2 |
| Gas | 739 to 844 Nm3/m3 at 81 to 88 % hydrogen | R2 |
| Hydrogen used | 1.67 wt% of the feed at 93 % of the sulfur; 80 to 105 Nm3/m3 at about 76 % | R3 table 4; R2 |
| Removed | sulfur 93 % (computed), metals over 90 %; run of 11 months | R3 |
| Run ends | at 420 to 421 C | R3, R4 |
| Hydroprocessing in general | an excursion is a sudden rise of 8 K or more; about 450 C is hazardous in any reactor; a hydrotreater may depressure by hand, a hydrocracker automatically; to half the pressure in 15 minutes | R5, R6, reader only |

**Two check points for the model's residue catalyst**
| | Fresh, a pilot (R2 example 6) | A whole run, a design case (R3 example 1) |
|---|---|---|
| Oil | Kuwait reduced crude, half of the crude; 16 ppm nickel, 54 ppm vanadium; sulfur about 4.1 to 4.6 wt% (the digit is lost) | Middle Eastern atmospheric residues, 4.0 wt% sulfur, 100 ppm metals |
| Conditions | mean 358 C, 142 bar gauge, 0.53 /h, 752 Nm3/m3 at 88 % hydrogen, day 7 | mean 390 C over the run, hydrogen 150 bar, 0.17 /h |
| Result | **1.11 wt% of sulfur left** (75 to 78 % removed); nickel 4.7, vanadium 6.1 ppm left (86 % together) | 93 % of the sulfur, over 90 % of the metals |

**What it changes**
- **The rise.** 28 K is a ceiling of hydrotreating in general (S11), not a residue unit's normal rise. For U-400 at rest: no bed over 25 K, the metals beds at 10 to 15 K. The sum over all beds 70 K by R1; by R3's 1.67 wt% of hydrogen at about 60 kJ a mole and 4.5 kJ/(kg K) of oil and gas it comes to about 110 K (*computed*): so 70 to 110 K. Six beds at 28 K, 168 K, would be twice a plant's.
- **The inlet.** 353 to 360 C for fresh catalyst is confirmed by a second, independent source. The simulator's first sizing of U-400 wants 290 to 315 C: the model's residue catalyst is 40 to 60 K too active, or its rise too large. The check points above say which.
- **Confirmed:** 0.32 /h (between 0.17 and 0.53), 138 bar (the low edge), the alarm at 425 C (runs end at 420), a quench of at most half of the gas (37 % found).
- **Still judgement:** the oil stopped at 440 C (10 K under what R5 calls hazardous). Six beds in two vessels is neither found nor contradicted.

**Not found:** a running residue unit's quench flow; alarm and trip set points stated for a residue unit; the 540 C+ cut's conversion; a diesel unit's run temperatures and shutdown limits. Paywalled and still the best: Lababidi 1998 (section 5); Alvarez, Ancheyta, Appl. Catal. A 2008, https://doi.org/10.1016/j.apcata.2008.09.010. Open but too large for the reader: https://publications.aston.ac.uk/id/document/110600.

## 8. How the units' controls work (as built, 2026-12-29)

**The quenches.** One program for every bed of U-300, U-400 and U-500.
- Its set follows the gas: the heat a bed's oil and gas bring over the next bed's inlet, over what a kilogram of the quench takes up from its own temperature. The meter reads kilograms, so the set goes through the gas's density; a loop that fills with light gas gets a new set by itself.
- A trim of at most half of the set, on the next bed's inlet temperature, takes what is left over.
- The valve opens at once and closes over 200 s, ten cycles. A thermowell reads a cycle or two late, and a bed answers its quench at once: a valve that closes as fast as it opens swings with the bed.
- It never asks for more than its valve's most, twice its set at rest.

**The header of U-500's one compressor.** K-501 feeds two reactors.
- R-501's gas goes through a flow valve. R-502's goes through a valve that holds the header in front of it at 139 bar (V-502), and takes the rest.
- Why: the branch that takes the rest must hold the header. Without that valve the way with the least resistance takes the gas, and the other reactor gets no pressure.
- A real unit's other form: a flow controller on each branch, and the compressor's spillback holds the header. The spillback then carries what neither branch asks for. **Open to the owner.**

**U-400's two product columns.** T-403's drum gives no gas at its set points: its condenser is a total one. Its gas outlet stays open for what a disturbed column gives.

**What U-400's oils are measured against.** At least 97 % of the feed less the sulfur that left it. The limit guards that the unit makes oil and not gas. Sulfur gone as hydrogen sulfide is no oil lost, and how much there is
depends on the crude. Over the whole feed the oils are 96.9 % on fresh catalyst; over the feed less its sulfur 99.2 %.

**Open**
| | What the model does | What a real bed does |
|---|---|---|
| A bed holds no heat | its temperatures answer a change of inlet, gas or quench in the next cycle | some hundred tonnes of catalyst hold them back for minutes, so a bed's swing is damped. The slow closing of the quench valve stands in for a part of it |
| A bed after a load of the world | shows no pressure drop until its first cycle: its state is solved again, not saved | - |
| A bed's drop follows the flow of its last cycle | cold oil meets a drop larger than the pressure in front of the bed; the line stops for a cycle, the drop falls to none, the oil comes again. U-400's R-402 at 59 C: 6.4 bar where 1.5 bar stand | the flow settles where the drop meets the pressure there is. Approved: the drop as a resistance the step sees (the column thread's) |

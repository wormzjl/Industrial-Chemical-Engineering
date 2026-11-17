# holdout-paper-check

Checks five solid carbon dioxide holdout tables in `src/test/resources/science/thermo/solid-co2-holdouts/` against the
tables of their papers. Batch `2026-11-16-solute-reaction-system`, package WPN-2 (2026-11-17).

| Table | Paper |
|---|---|
| `le-trebble-2007-jced-52-683.tsv` | Le and Trebble 2007, J. Chem. Eng. Data 52, 683, tables 1 to 3 |
| `zhang-2011-jced-56-2971.tsv` | Zhang et al. 2011, J. Chem. Eng. Data 56, 2971, table 1 |
| `shen-2012-jced-57-2296.tsv` | Shen et al. 2012, J. Chem. Eng. Data 57, 2296, tables 1 to 3 |
| `xiong-2015-jced-60-3077.tsv` | Xiong et al. 2015, J. Chem. Eng. Data 60, 3077, tables 4 to 6 |
| `souza-2020-fpe-522-112762-svle.tsv` | Souza et al. 2020, Fluid Phase Equilib. 522, 112762, table 5 |

## The papers' text

The scripts read the papers as plain text. The papers are copyrighted: their text is not tracked and never goes into the
repository. Make it from your own copies of the papers, into a folder outside the tracked tree (for example `tmp/<name>/`):

```bash
pdftotext -layout le2007.pdf le2007.txt
```

The file names are `le2007.txt`, `zhang2011.txt`, `shen2012.txt`, `xiong2015.txt` and `souza2020.txt`. The scripts find the
tables by their line numbers in that layout (pdftotext of Poppler); another converter or version can move them.

## Scripts

Run from the worktree root.

- `node tools/holdout-paper-check/compare.mjs <text folder>`: per table, the points of the file and of the paper, how many
  match at the paper's printed precision and how many digit for digit, and the points found on one side only.
- `node tools/holdout-paper-check/paper-digits.mjs <text folder> <out folder>`: writes the Zhang and Shen tables with the
  digits their papers print into `<out folder>` and lists every changed value. On the tracked tables it changes 0 values.

## Result (2026-11-17)

Before WPN-2 the tables came from an archive's compilation of the papers. Zhang held 12 pressures with a decimal the paper
does not print (1342.4 against 1342, 869.5 against 869, 447.6 against 448), and Shen held 39 mole fractions with a digit
more than the paper (0.003701 against 0.00370) and one with a trailing zero less. WPN-2 took the papers' digits.

| Table | Points | Matched | Digit for digit |
|---|---|---|---|
| Le and Trebble 2007 | 103 | 103 | 103 |
| Zhang 2011 | 17 | 17 | 17 |
| Shen 2012 | 63 | 63 | 63 |
| Xiong 2015 (binary, with N2, with C2H6) | 64 + 77 + 53 | 194 | 194 |
| Souza 2020 | 7 | 7 | 7 |

Xiong's note under table 6 gives n = 52; the table holds 53 rows, and all 53 are in the file.

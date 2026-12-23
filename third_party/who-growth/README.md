# WHO growth tables

The app shows percentiles of weight, length and head circumference from
these tables (see LICENSE.md for their licence, which is the WHO's and not
the MIT licence of this repository).

| File | WHO expanded table, z-scores, by day 0 to 1856 |
|---|---|
| `wfa_male.csv`, `wfa_female.csv` | Weight-for-age, boys and girls (kg) |
| `lhfa_male.csv`, `lhfa_female.csv` | Length/height-for-age, boys and girls (cm) |
| `hcfa_male.csv`, `hcfa_female.csv` | Head circumference-for-age, boys and girls (cm) |

Each file is `day,l,m,s`: the Day, L, M and S columns of the WHO's Excel
file, values unchanged, one line per day. The other columns (SD4neg to
SD4) follow from L, M and S; when the files were made, every SD-2, SD0
and SD+2 value was checked against L, M and S (largest difference 0.02%,
the rounding in the WHO's file).

Sources, downloaded on 23 December 2026 from the WHO's pages
<https://www.who.int/tools/child-growth-standards/standards> (each
indicator's "Expanded tables"), with the SHA-256 of each Excel file:

| Excel file | SHA-256 |
|---|---|
| wfa-boys-zscore-expanded-tables.xlsx | b5b4748c6bfa5230e2eddafa1767629c349178b08d457f400b59422b8bfef86c |
| wfa-girls-zscore-expanded-tables.xlsx | ee3ae12cb96c6c5541cdf43665c03ce6c984f877859a183a5f6104eb06a49a6e |
| lhfa-boys-zscore-expanded-tables.xlsx | c4b1c9029ab9751a5f0888e32f35c7c0287a16d361885cf911ecf23b3f7f6b4f |
| lhfa-girls-zscore-expanded-tables.xlsx | 6aa2876319449a6b1f4d825848128902114ff53c67b92b86a0c5140846013059 |
| hcfa-boys-zscore-expanded-tables.xlsx | 89a657bc466e85f6c8f2e5e7f4635e969bdcf982bb71e519273e43896a1c3314 |
| hcfa-girls-zscore-expanded-tables.xlsx | 8eec3770d1027ce1b3b96a7b89fd1e77070558a7791b17b4462cda8a813324a3 |

Weight is in kg, length and head in cm, as in the WHO's tables; the app
converts its grams and millimetres. Weight uses the WHO's restricted
z-score beyond ±3 SD, as the WHO does for weight-based indicators.

# Selection and next-open quality · hold

ADR 0103 frozen at 4cf3f38. Reuse the [ADR 0101 input and instructions](../opportunity-quality/README.md), replacing quality with feasibility. Keep FEASIBILITY rows, strip the first field and use the results.csv header. Input SHA256 1d538f1622c6548cdc14966f09efb9d02d03459b4bbcd4df321070802ca29646.

The 36 ALL rows reproduce prior resolved counts and mean net R to rounding. ALL is a control. The denominator is original resolved simulations within each family, period and cost scenario. Unresolved includes unavailable and end-of-data results. Blank means no sample. Each dropped trade contributes zero to perOpportunityR. Scenarios and families overlap. Cost stress changes both selection and outcome. The feasibility screen uses a slipped opening fill plus a conservative full round-trip allowance for the price test. The simulator charges its standard costs once.

| Filter | Normal cost retained out of 11,642 | Cells with 30 retained out of 36 | Positive cells with 30 retained | Cell passes |
| --- | ---: | ---: | ---: | ---: |
| Directional room | 683 | 10 | 1 | 1 |
| Entry feasibility | 460 | 6 | 0 | 0 |
| Both | 27 | 0 | 0 | 0 |

Only December Gold trend pullback room passed locally (+0.271 R on 37 retained). Stress retained 26, below minimum. Neither the other periods nor any other family established repeatability. A positive cell selected from many comparisons cannot justify promotion. Combined filtering would remove almost all observations. Preserve current trading settings.

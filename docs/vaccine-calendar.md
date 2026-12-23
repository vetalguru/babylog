# Vaccination plan: sources

The app's vaccination plan (`VaccinePlan.kt`) follows the routine doses by
age of Ukraine's **Calendar of preventive vaccinations**, chapter 1 of
section II, as in force from **1 January 2026**. Doses for risk groups,
catch-up schemes and doses by epidemic indications are left to the doctor.

| Age | Vaccination |
|---|---|
| birth (before leaving the maternity ward) | BCG (tuberculosis) |
| 2, 4 and 6 months | DTaP-IPV-Hib-HepB (whooping cough, diphtheria, tetanus, polio, Hib, hepatitis B), doses 1 to 3 |
| 12 months | MMR (measles, mumps, rubella), dose 1 |
| 18 months | DTaP-IPV-Hib-HepB, dose 4 |
| 4 years | MMR, dose 2 |
| 6 years | DT and IPV (diphtheria, tetanus, polio) |
| 12 years | HPV, one dose, for girls (12 to 13 years 11 months 29 days) |
| 16 years | Td (diphtheria, tetanus) |

Hepatitis B on the first day of life is for newborns of the risk groups the
calendar names, so it is not in the plan.

## Sources (checked 23 December 2026)

- MOZ order No. 595 of 16.09.2011 "On the procedure of preventive
  vaccinations in Ukraine…", which approves the Calendar.
- MOZ order No. 396 of 05.03.2025 "On amendments to the Calendar of
  preventive vaccinations in Ukraine" (registered with the Ministry of
  Justice on 19.03.2025, No. 443/43849), new wording of chapters 1 and 2 of
  section II, in force from 01.01.2026:
  <https://moz.gov.ua/uk/decrees/nakaz-moz-ukrayini-vid-05-03-2025-396-pro-vnesennya-zmin-do-kalendarya-profilaktichnih-sheplen-v-ukrayini-2>
- MOZ order No. 1722 of 14.11.2025 "On approval of amendments to the
  Calendar of preventive vaccinations in Ukraine" (HPV: one dose for girls
  12 to 13 years 11 months 29 days from 01.01.2026):
  <https://moz.gov.ua/uk/decrees/nakaz-moz-ukrayini-vid-14-11-2025-1722-pro-zatverdzhennya-zmin-do-kalendarya-profilaktichnih-sheplen-v-ukrayini>
- MOZ's page on the calendar: <https://moz.gov.ua/uk/kalendar-profilaktichnih-scheplen>
- Cabinet of Ministers news of 02.01.2026 on the updated calendar (second
  MMR dose moved from 6 to 4 years):
  <https://www.kmu.gov.ua/news/v-ukraini-pochynaie-diiaty-onovlenyi-natsionalnyi-kalendar-profilaktychnykh-shcheplen>

When the calendar changes, update `VaccinePlan.DOSES`, `VaccinePlan.EDITION`
and this file together; `VaccinePlanTest.theCalendarByAge` pins the table.
The plan is a reminder, not medical advice: the pediatrician decides.

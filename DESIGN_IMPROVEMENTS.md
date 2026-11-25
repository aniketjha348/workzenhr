# Design Improvements

This document tracks implementation against `DESIGN_AUDIT.md`. Status will be updated as changes are made and verified.

## Planned implementation order

1. Canonical status primitive and status usage cleanup.
2. DataTable filter value support and consistent loading/error states.
3. Accessible form labels and select names in high-traffic dialogs.
4. Overlay keyboard/focus behavior for notifications and mobile sidebar.
5. Dialog scroll container and mobile action visibility.
6. Shared formatting helpers and dashboard date fix.
7. Mojibake/contact action cleanup in admin and signup surfaces.
8. Platform-user password masking.
9. Form grouping and dashboard polish.
10. Final responsive/accessibility verification and quality scoring.

## Change log

No implementation changes have been made yet in this design mission. The three audit documents were created first as required.

## Verification checklist

- [ ] `bun run typecheck`
- [ ] `bun run lint`
- [ ] `bun test tests/`
- [ ] `bunx next build`
- [ ] Browser check at 1440×900
- [ ] Browser check at 1280×800
- [ ] Browser check at 1024×768
- [ ] Browser check at 768×1024
- [ ] Browser check at 390×844
- [ ] No console errors on checked pages
- [ ] No horizontal overflow on checked pages
- [ ] Commit and push after verification

## Final quality scores

Scores will be assigned after implementation and visual verification. Dimensions:

1. Brand identity preservation
2. Visual consistency
3. Professional appearance
4. Enterprise readiness
5. Usability
6. Accessibility
7. Responsive quality
8. Information hierarchy
9. Interaction quality
10. Component reusability

// Maintained statutory presets (entry point preserved; split into PT/LWF/per-FY files).

export type { PtSlabPreset, PtStatePreset } from "./statutory-presets-pt";
export { PT_OPEN_ENDED_CAP, PT_PRESETS_LAST_REVIEWED, PT_STATE_PRESETS, februaryPtAmount, presetByCode, presetToSlabRows, ptForPreset } from "./statutory-presets-pt";
export type { LwfPreset } from "./statutory-presets-lwf";
export { LWF_PRESETS, lwfPresetForState } from "./statutory-presets-lwf";
export type { FyStatutoryPreset } from "./statutory-presets-fy";
export { FY_STATUTORY_PRESETS, financialYearForDate, presetForFinancialYear } from "./statutory-presets-fy";

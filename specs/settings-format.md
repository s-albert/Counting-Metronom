# Settings file format

The Load and Save actions exchange a UTF-8 JSON object. Save emits all properties below. Load accepts partial objects and applies only properties that are present.

```json
{
  "bpm": 100,
  "beats": 4,
  "volumes": [1.0, 1.0, 1.0],
  "clickSounds": [0, 0, 0],
  "trackEnabled": [true, true, true],
  "pattern": [
    [true, true, true, true, false, false, false, false, false, false, false, false, false, false, false, false],
    [true, true, true, true, false, false, false, false, false, false, false, false, false, false, false, false],
    [true, true, true, true, false, false, false, false, false, false, false, false, false, false, false, false]
  ]
}
```

## Fields

| Field | Type | Meaning and accepted shape |
| --- | --- | --- |
| `bpm` | integer | Tempo; clamped to 20–200 on load. |
| `beats` | integer | Beats per bar; clamped to 1–16 on load. |
| `volumes` | number array | Up to three normalized track volumes. UI displays/clamps each to 0–1. |
| `clickSounds` | integer array | Up to three sound indices. Voice track: 0 Female, 1 Male. Click tracks: 0 Click, 1 Wood, 2 Mokugyo. |
| `trackEnabled` | boolean array | Up to three track enable flags. |
| `pattern` | array of boolean arrays | Up to three tracks, each up to 16 steps. `true` means the step is enabled. |

Track array order is fixed: Counting Voice, Down-Beat, Up-Beat. Short arrays leave remaining current values unchanged. Pattern rows and columns are likewise applied only where supplied. Extra tracks or steps are ignored.

The current loader expects correctly typed JSON values. Invalid JSON, wrong types, or unreadable documents are reported as a load failure. The format has no explicit version field; additions should remain backward compatible by making new properties optional.

Private activity preferences are a separate Android storage mechanism and are not this exported JSON format.

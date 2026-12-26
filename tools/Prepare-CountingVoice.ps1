param(
    [string]$InputDirectory = [IO.Path]::GetTempPath(),
    [string]$OutputDirectory = (Join-Path $PSScriptRoot "../app/src/main/res/raw"),
    [string]$OutputPrefix = "count"
)
$ErrorActionPreference = "Stop"

# Offline asset processing only: no application source files are modified.
# Piper inputs: metronome-count-1.wav through metronome-count-16.wav.
# Validate every recording before publishing any replacement.
$recordings = @()
foreach ($number in 1..16) {
    $path = Join-Path $InputDirectory "metronome-count-$number.wav"
    $reader = [IO.BinaryReader]::new([IO.File]::OpenRead($path))
    try {
        if ([Text.Encoding]::ASCII.GetString($reader.ReadBytes(4)) -ne "RIFF") { throw "Invalid WAV: $path" }
        $null = $reader.ReadInt32()
        if ([Text.Encoding]::ASCII.GetString($reader.ReadBytes(4)) -ne "WAVE") { throw "Invalid WAV: $path" }
        $rate = 0
        $pcm = $null
        while ($reader.BaseStream.Position + 8 -le $reader.BaseStream.Length) {
            $tag = [Text.Encoding]::ASCII.GetString($reader.ReadBytes(4))
            $size = $reader.ReadInt32()
            if ($size -lt 0 -or $size -gt $reader.BaseStream.Length - $reader.BaseStream.Position) { throw "Invalid chunk" }
            $end = $reader.BaseStream.Position + $size + ($size % 2)
            if ($tag -eq "fmt ") {
                if ($reader.ReadInt16() -ne 1 -or $reader.ReadInt16() -ne 1) { throw "Expected mono PCM" }
                $rate = $reader.ReadInt32()
                $null = $reader.ReadInt32()
                $null = $reader.ReadInt16()
                if ($reader.ReadInt16() -ne 16) { throw "Expected PCM16" }
            } elseif ($tag -eq "data") {
                $pcm = $reader.ReadBytes($size)
            }
            $reader.BaseStream.Position = $end
        }
        if ($rate -le 0 -or !$pcm -or $pcm.Length % 2) { throw "Incomplete WAV: $path" }
    } finally { $reader.Dispose() }

    $samples = [int16[]]::new($pcm.Length / 2)
    [Buffer]::BlockCopy($pcm, 0, $samples, 0, $pcm.Length)
    # -46 dB threshold with 5 ms pre-roll preserves consonant attacks.
    $first = 0
    while ($first -lt $samples.Length -and [Math]::Abs([int]$samples[$first]) -lt 164) { $first++ }
    $last = $samples.Length - 1
    while ($last -ge $first -and [Math]::Abs([int]$samples[$last]) -lt 164) { $last-- }
    if ($last -le $first) { throw "Silent recording: $number" }
    $first = [Math]::Max(0, $first - [int]($rate * 0.005))
    $last = [Math]::Min($samples.Length - 1, $last + [int]($rate * 0.025))
    $length = $last - $first + 1
    $peak = 0
    $energy = 0.0
    foreach ($i in $first..$last) {
        $value = [int]$samples[$i]
        $peak = [Math]::Max($peak, [Math]::Abs($value))
        $energy += [double]$value * $value
    }
    # Match levels at -18 dBFS RMS, capped at -3 dBFS peak.
    $gain = [Math]::Min(4125.0 / [Math]::Sqrt($energy / $length), 23197.0 / $peak)
    $output = [int16[]]::new($length)
    $fade = [Math]::Max(1, [int]($rate * 0.002))
    for ($i = 0; $i -lt $length; $i++) {
        $envelope = [Math]::Min(1.0, [Math]::Min($i, $length - 1 - $i) / [double]$fade)
        $output[$i] = [int16][Math]::Round($samples[$first + $i] * $gain * $envelope)
    }
    $bytes = [byte[]]::new($length * 2)
    [Buffer]::BlockCopy($output, 0, $bytes, 0, $bytes.Length)
    $recordings += @{ Number = $number; Rate = $rate; Bytes = $bytes }
    Write-Output ("Count {0}: {1:N3}s, {2} Hz, mono PCM16" -f $number, ($length / [double]$rate), $rate)
}
foreach ($recording in $recordings) {
    $path = Join-Path $OutputDirectory ("{0}_{1}.wav" -f $OutputPrefix, $recording.Number)
    $writer = [IO.BinaryWriter]::new([IO.File]::Create($path))
    try {
        $writer.Write([Text.Encoding]::ASCII.GetBytes("RIFF"))
        $writer.Write([int](36 + $recording.Bytes.Length))
        $writer.Write([Text.Encoding]::ASCII.GetBytes("WAVEfmt "))
        $writer.Write([int]16)
        $writer.Write([int16]1)
        $writer.Write([int16]1)
        $writer.Write([int]$recording.Rate)
        $writer.Write([int]($recording.Rate * 2))
        $writer.Write([int16]2)
        $writer.Write([int16]16)
        $writer.Write([Text.Encoding]::ASCII.GetBytes("data"))
        $writer.Write([int]$recording.Bytes.Length)
        $writer.Write([byte[]]$recording.Bytes)
    } finally { $writer.Dispose() }
}

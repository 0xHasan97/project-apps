# Builds the smallest possible Matroska file that holds a still picture and a silent
# E-AC-3 (Dolby Digital Plus) sound track, for checking what a phone does with it.
# No encoder is needed: E-AC-3 stores independent frames, so frames of all zeros are a
# legal silent stream, and a lone PNG frame is a legal one-frame video track.
param(
    [string]$Out = (Join-Path $PSScriptRoot "eac3-silent.mkv")
)

$ErrorActionPreference = "Stop"

function Vint([long]$value) {
    # EBML variable length integer, shortest form.
    for ($len = 1; $len -le 8; $len++) {
        $max = [math]::Pow(2, (7 * $len)) - 2
        if ($value -lt $max) { break }
    }
    $bytes = New-Object byte[] $len
    for ($i = $len - 1; $i -ge 0; $i--) {
        $bytes[$i] = [byte]($value -band 0xFF)
        $value = $value -shr 8
    }
    $bytes[0] = $bytes[0] -bor [byte](1 -shl (8 - $len))
    return , $bytes
}

function Element([int]$id, [byte[]]$payload) {
    # Ids are written as-is (they already carry their own length marker).
    $idBytes = @()
    $v = $id
    while ($v -gt 0) { $idBytes = , [byte]($v -band 0xFF) + $idBytes; $v = $v -shr 8 }
    return , ([byte[]]($idBytes) + (Vint $payload.Length) + $payload)
}

function Bytes([byte[]]$a, [byte[]]$b) { return , [byte[]]($a + $b) }
function UIntBytes([long]$value) {
    $list = @()
    do { $list = , [byte]($value -band 0xFF) + $list; $value = $value -shr 8 } while ($value -gt 0)
    return , [byte[]]$list
}
function TextBytes([string]$text) { return , [System.Text.Encoding]::ASCII.GetBytes($text) }

# ---- one PNG frame (1920x1080, grey) ---------------------------------------
function MakePng([int]$width, [int]$height) {
    $raw = New-Object System.Collections.Generic.List[byte]
    for ($y = 0; $y -lt $height; $y++) {
        $raw.Add(0)                                  # filter: none
        for ($x = 0; $x -lt $width; $x++) {
            $raw.Add(32); $raw.Add(36); $raw.Add(40) # a dark blue-grey frame
        }
    }
    $deflate = New-Object System.IO.MemoryStream
    $z = New-Object System.IO.Compression.DeflateStream($deflate, [System.IO.Compression.CompressionLevel]::Fastest, $true)
    $z.Write($raw.ToArray(), 0, $raw.Count)
    $z.Dispose()
    # A PNG holds a zlib stream: two byte header, deflate data, Adler-32 of the raw bytes.
    $a = 1; $b = 0
    foreach ($byte in $raw.ToArray()) {
        $a = ($a + $byte) % 65521
        $b = ($b + $a) % 65521
    }
    $adler = (($b -shl 16) -bor $a)
    $idat = [byte[]]@(0x78, 0x9C) + $deflate.ToArray() +
        [byte[]]@([byte](($adler -shr 24) -band 0xFF), [byte](($adler -shr 16) -band 0xFF),
                  [byte](($adler -shr 8) -band 0xFF), [byte]($adler -band 0xFF))

    function Chunk([string]$type, [byte[]]$data) {
        $len = $data.Length
        $out = [System.IO.MemoryStream]::new()
        $out.Write([byte[]]@([byte](($len -shr 24) -band 0xFF), [byte](($len -shr 16) -band 0xFF),
                [byte](($len -shr 8) -band 0xFF), [byte]($len -band 0xFF)), 0, 4)
        $out.Write([System.Text.Encoding]::ASCII.GetBytes($type), 0, 4)
        $out.Write($data, 0, $data.Length)
    # PNG chunks end with a CRC-32 of the type and the data.
    $crc = [uint32]4294967295
    foreach ($byte in ([System.Text.Encoding]::ASCII.GetBytes($type) + $data)) {
        $crc = [uint32]($crc -bxor [uint32]$byte)
        for ($k = 0; $k -lt 8; $k++) {
            if ($crc -band 1) { $crc = [uint32](($crc -shr 1) -bxor [uint32]3988292384) }
            else { $crc = [uint32]($crc -shr 1) }
        }
    }
    $crc = [uint32]($crc -bxor [uint32]4294967295)
    $out.Write([byte[]]@([byte](($crc -shr 24) -band 0xFF), [byte](($crc -shr 16) -band 0xFF),
            [byte](($crc -shr 8) -band 0xFF), [byte]($crc -band 0xFF)), 0, 4)
    return , $out.ToArray()
    }

    $ihdr = [System.IO.MemoryStream]::new()
    foreach ($v in @($width, $height)) {
        $ihdr.Write([byte[]]@([byte](($v -shr 24) -band 0xFF), [byte](($v -shr 16) -band 0xFF),
                [byte](($v -shr 8) -band 0xFF), [byte]($v -band 0xFF)), 0, 4)
    }
    $ihdr.Write([byte[]]@(8, 2, 0, 0, 0), 0, 5)   # 8 bit, truecolour, no interlace

    $png = [byte[]]@(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    $png += Chunk "IHDR" $ihdr.ToArray()
    $png += Chunk "IDAT" $idat
    $png += Chunk "IEND" ([byte[]]@())
    return , $png
}

# ---- E-AC-3 -----------------------------------------------------------------
# Frame size code -> bytes per frame, from the standard's table (48kHz 32kBps).
$frameSize = 256
$frames = 100          # 100 frames of 32 ms = 3.2 seconds
$eac3 = New-Object System.Collections.Generic.List[byte]
for ($f = 0; $f -lt $frames; $f++) {
    $frame = New-Object byte[] $frameSize
    $frame[0] = 0x0B                       # sync word 0x0B77
    $frame[1] = 0x77
    $frame[2] = 0x00                       # no CRC1
    $frame[3] = 0x50                       # fscod = 0 (48 kHz), numblkscod = 2 (3 blocks)
    $frame[4] = 0x0F                       # acmod = 0 (1+1), lfeon = 1
    $frame[5] = 0x00                       # bsid 16, no bitstream info in this form
    $eac3.AddRange($frame)
}
$eac3Bytes = $eac3.ToArray()

# ---- EBML structure ---------------------------------------------------------
$docType = Element 0x4282 (TextBytes "matroska")

$header = Element 0x1A45DFA3 (Bytes (Element 0x4286 (UIntBytes 1)) (Bytes $docType (Element 0x4287 (UIntBytes 4))))

$ebmlVersion = Element 0x4286 (UIntBytes 1)
$ebmlReadVersion = Element 0x42F7 (UIntBytes 1)
$ebmlMaxIdLength = Element 0x42F2 (UIntBytes 4)
$ebmlMaxSizeLength = Element 0x42F8 (UIntBytes 8)
$docTypeEl = Element 0x4282 (TextBytes "matroska")
$docTypeVersion = Element 0x4287 (UIntBytes 4)
$docTypeReadVersion = Element 0x4285 (UIntBytes 2)
$ebml = Element 0x1A45DFA3 (Bytes $ebmlVersion (Bytes $ebmlReadVersion (Bytes $ebmlMaxIdLength (Bytes $ebmlMaxSizeLength (Bytes $docTypeEl (Bytes $docTypeVersion $docTypeReadVersion))))))

$timecodeScale = Element 0x2AD7B1 (UIntBytes 1000000)      # 1 ms
$duration = Element 0x4489 ([byte[]]@(0x40, 0x8C, 0x20, 0x00, 0x00, 0x00, 0x00, 0x00))  # 3.6 s as float
$muxingApp = Element 0x4D80 (TextBytes "EverythingMoe test")
$writingApp = Element 0x5741 (TextBytes "EverythingMoe test")
$segmentInfo = Element 0x1549A966 (Bytes $timecodeScale (Bytes $duration (Bytes $muxingApp $writingApp)))

$tracks = New-Object System.Collections.Generic.List[byte]
# track 1: the still picture (PNG inside an MJPEG-style track is not allowed, so the
# picture track is declared as a plain video track with the PNG as its codec).
$videoCodec = Element 0x86 (TextBytes "V_PNG")
$videoType = Element 0x83 (UIntBytes 1)
$videoTrackNumber = Element 0xD7 (UIntBytes 1)
$videoUid = Element 0x73C5 (UIntBytes 1)
$video = Element 0xE0 $videoCodec
$videoSettings = Element 0xE1 ([byte[]]@(0x50, 0x80, 0x07, 0x80, 0x04, 0x38))
$videoTrack = Element 0xAE (Bytes $videoTrackNumber (Bytes $videoUid (Bytes $videoType (Bytes $video $videoSettings))))
# track 2: the E-AC-3 sound
$audioCodec = Element 0x86 (TextBytes "A_EAC3")
$audioType = Element 0x83 (UIntBytes 2)
$audioTrackNumber = Element 0xD7 (UIntBytes 2)
$audioUid = Element 0x73C5 (UIntBytes 2)
$audioChannels = Element 0x9F (UIntBytes 2)
$audioRate = Element 0xB5 ([byte[]]@(0x48, 0xAC, 0x44, 0x00, 0x00, 0x00, 0x00, 0x00))  # 48000 as float
$audio = Element 0xE1 (Bytes $audioChannels $audioRate)
$audioTrack = Element 0xAE (Bytes $audioTrackNumber (Bytes $audioUid (Bytes $audioType (Bytes $audioCodec $audio))))
$tracksBytes = Element 0x1654AE6B (Bytes $videoTrack $audioTrack)

# clusters: every sound frame in one cluster per second, picture in the first.
function SimpleBlock([int]$track, [int]$ms, [byte[]]$payload) {
    $msBytes = [byte[]]@([byte](($ms -shr 8) -band 0xFF), [byte]($ms -band 0xFF))
    $flags = [byte[]]@(0x80)                        # keyframe
    $size = Vint $payload.Length
    return , (Element 0xA3 ([byte[]]($bytes = [byte[]]@($track) + $msBytes + $flags + $size + $payload)))
}

$clusters = New-Object System.Collections.Generic.List[byte]
$clusterTime = Element 0xE7 (UIntBytes 0)
$picture = Element 0xE7 (UIntBytes 0)
$png = MakePng 480 270
$block = New-Object System.Collections.Generic.List[byte]
$block.Add(0x81)                                    # track 1
$block.Add(0); $block.Add(0)                        # timecode
$block.Add(0x80)                                    # keyframe
$block.AddRange((Vint $png.Length))
$block.AddRange([byte[]]$png)
$clustersBody = [byte[]]$block.ToArray()
for ($f = 0; $f -lt $frames; $f++) {
    $ms = $f * 32
    $frame = New-Object byte[] $frameSize
    $frame[0] = 0x0B; $frame[1] = 0x77
    $frame[3] = 0x50; $frame[4] = 0x0F; $frame[5] = 0x00
    $b = New-Object System.Collections.Generic.List[byte]
    $b.Add(0x82)
    $b.Add([byte](($ms -shr 8) -band 0xFF)); $b.Add([byte]($ms -band 0xFF))
    $b.Add(0x80)
    $b.AddRange((Vint $frameSize))
    $b.AddRange($frame)
    $clustersBody += $b.ToArray()
}
$cluster = Element 0x1F43B675 (Bytes $clusterTime $clustersBody)

$segment = Element 0x18538067 (Bytes $segmentInfo (Bytes $tracksBytes $cluster))
$file = [byte[]]($ebml + $segment)
[System.IO.File]::WriteAllBytes($Out, $file)
Write-Host ("Wrote $Out ({0} bytes)" -f $file.Length)

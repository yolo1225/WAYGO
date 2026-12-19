$originalPath = $env:Path
try {
    # Windows 从富文本复制的路径可能含有方向控制字符，导致 Testcontainers 无法解析。
    $env:Path = $env:Path -replace '\p{Cf}', ''
    mvn -B verify
    exit $LASTEXITCODE
} finally {
    $env:Path = $originalPath
}

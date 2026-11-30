<#
.SYNOPSIS
    Resuelve el fat jar ejecutable más reciente de target sin fijar la versión.

.DESCRIPTION
    Busca target/asistencia-<versión>-jar-with-dependencies.jar y devuelve el de
    versión más alta. La comparación es numérica y no textual, de modo que la
    3.10.0 gana a la 3.9.0 y subir la versión en pom.xml no obliga a editar los
    scripts de arranque ni de migración.

    El archivo se ejecuta con dot-sourcing desde los demás scripts:
        . (Join-Path $PSScriptRoot 'jar-ejecutable.ps1')
#>

<#
.SYNOPSIS
    Devuelve la ruta del fat jar más reciente o $null si todavía no se compiló.

.PARAMETER RaizProyecto
    Directorio que contiene pom.xml y la carpeta target.
#>
function Obtener-JarEjecutable {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$RaizProyecto
    )

    $directorio = Join-Path $RaizProyecto 'target'
    if (-not (Test-Path -LiteralPath $directorio -PathType Container)) {
        return $null
    }

    $candidatos = @(Get-ChildItem -LiteralPath $directorio -File `
            -Filter 'asistencia-*-jar-with-dependencies.jar')
    if ($candidatos.Count -eq 0) {
        return $null
    }

    $masReciente = $candidatos |
        Sort-Object -Property @{ Expression = { ConvertTo-VersionAsistencia -Nombre $_.Name } } |
        Select-Object -Last 1
    return $masReciente.FullName
}

<#
.SYNOPSIS
    Extrae la versión numérica del nombre de un jar de asistencia.

.DESCRIPTION
    Un nombre que no sigue el patrón (por ejemplo, una copia manual) se trata
    como la versión 0.0.0, así que nunca gana sobre un jar versionado.
#>
function ConvertTo-VersionAsistencia {
    param([Parameter(Mandatory)][string]$Nombre)

    $coincidencia = [regex]::Match(
        $Nombre,
        '^asistencia-(?<version>[0-9]+(?:\.[0-9]+){1,3})(?:-[0-9A-Za-z.]+)?-jar-with-dependencies\.jar$')
    if (-not $coincidencia.Success) {
        return [version]'0.0.0'
    }

    $version = $null
    if ([version]::TryParse($coincidencia.Groups['version'].Value, [ref]$version)) {
        return $version
    }
    return [version]'0.0.0'
}

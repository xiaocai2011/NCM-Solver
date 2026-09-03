package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile
import java.io.File

expect fun copyFile(src: File, dst: PlatformFile)
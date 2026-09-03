package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile
import java.io.InputStream

expect fun PlatformFile.toInputStream(): InputStream?
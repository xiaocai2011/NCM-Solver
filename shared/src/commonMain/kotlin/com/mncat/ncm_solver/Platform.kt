package com.mncat.ncm_solver

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
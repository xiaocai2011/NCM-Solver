package com.mncat.ncm_solver

fun showSize(byteArraySize: Long): String {
    return if (byteArraySize >= 1024 * 1024) {
        "%.2f MB".format(byteArraySize.toFloat() / 1024 / 1024)
    } else if (byteArraySize >= 1024) {
        "%.2f KB".format(byteArraySize.toFloat() / 1024)
    } else {
        "$byteArraySize B"
    }
}
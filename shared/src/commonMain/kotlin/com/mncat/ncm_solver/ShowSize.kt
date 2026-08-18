package com.mncat.ncm_solver

fun showSize(byteArraySize: Int): String {
    if (byteArraySize >= 1024 * 1024) {
        return "%.2f MB".format(byteArraySize.toFloat() / 1024 / 1024)
    }
    if (byteArraySize >= 1024) {
        return "%.2f KB".format(byteArraySize.toFloat() / 1024)
    } else {
        return "$byteArraySize B"
    }
}
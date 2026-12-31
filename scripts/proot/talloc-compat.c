// Adapted from Samba's lib/replace/replace.c (rep_memset_explicit).
// Copyright (C) Andrew Tridgell and the Samba Team
// SPDX-License-Identifier: LGPL-3.0-or-later
#include <string.h>

void *rep_memset_explicit(void *block, int c, size_t size)
{
    void *ptr = memset(block, c, size);
    __asm__ volatile("" : : "r"(block) : "memory");
    return ptr;
}

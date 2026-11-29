/*
 * FUTO Swipe ITrie interface
 * Copyright (C) FUTO 2026
 * SPDX-License-Identifier: GPL-3.0-only
 */
#ifndef BRRBOARD_FUTO_ITRIE_H
#define BRRBOARD_FUTO_ITRIE_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
#define TrieId uint32_t
struct ITrieVTable {
    int (*num_chars)(void*);
    TrieId (*root)(void*);
    int (*get_char_idx)(void*, TrieId);
    uint32_t (*get_child_count)(void*, TrieId);
    TrieId (*get_child)(void*, TrieId, uint32_t);
    bool (*is_word)(void*, TrieId);
    float (*get_log_frequency)(void*, TrieId);
    uint16_t (*get_depth)(void*, TrieId);
    const char *(*get_word)(void*, TrieId);
    void (*end_search)(void*);
};
struct ITrie { void *userdata; const struct ITrieVTable *vtable; };
#ifdef __cplusplus
}
#endif
#endif

// Copyright (C) 2026 GeekPigeon
// proxy-libintl equivalent for the Android cross build (W-native).
//
// glib's meson requires `dependency('intl')` to resolve; bionic has no
// gettext, and glib's own proxy-libintl fallback subproject is not vendored
// in the release tarball. This header provides stub implementations exactly
// like proxy-libintl does: messages pass through untranslated. The library
// side is an empty archive (intl_dummy.c) so that meson's
// find_library('intl') succeeds; all symbols come from these static inline
// definitions.
#ifndef MIDIPIGEON_STUB_LIBINTL_H
#define MIDIPIGEON_STUB_LIBINTL_H

#ifdef __cplusplus
extern "C" {
#endif

static inline const char* gettext(const char* msgid) { return msgid; }
static inline const char* ngettext(const char* msgid, const char* plural, unsigned long n) {
    return n == 1 ? msgid : plural;
}
static inline const char* dgettext(const char* domain, const char* msgid) {
    (void)domain;
    return msgid;
}
static inline const char* dcgettext(const char* domain, const char* msgid, int category) {
    (void)domain;
    (void)category;
    return msgid;
}
static inline const char* dngettext(const char* domain, const char* msgid, const char* plural,
                                    unsigned long n) {
    (void)domain;
    return n == 1 ? msgid : plural;
}
static inline const char* dcngettext(const char* domain, const char* msgid, const char* plural,
                                     unsigned long n, int category) {
    (void)domain;
    (void)category;
    return n == 1 ? msgid : plural;
}
static inline const char* textdomain(const char* domain) { return domain; }
static inline const char* bindtextdomain(const char* domain, const char* dir) {
    (void)domain;
    (void)dir;
    return "";
}
static inline const char* bind_textdomain_codeset(const char* domain, const char* codeset) {
    (void)domain;
    (void)codeset;
    return "UTF-8";
}

#ifdef __cplusplus
}
#endif

#endif  // MIDIPIGEON_STUB_LIBINTL_H

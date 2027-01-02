#pragma once
// polyg2p, see native/polyg2p.
void *_Nullable arvio_words_open(const char *_Nonnull directory);
char *_Nullable arvio_words_say(const void *_Nonnull engine, const char *_Nonnull text, const char *_Nonnull language);
void arvio_words_free(char *_Nullable text);
void arvio_words_close(void *_Nullable engine);

// SoulTerm X - on-device inference bridge (llama.cpp, CPU only).
// One model at a time. Two contexts on that model: the router keeps the tool catalogue in
// its KV cache for the whole session, the talker gets its own KV so answering a question
// cannot evict the catalogue.
#include <jni.h>
#include <sys/stat.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "llama.h"
#include <chrono>

namespace {

// A cached prefix bigger than this is not worth keeping on the phone's storage.
const long long PREFIX_STATE_MAX_BYTES = 128LL * 1024 * 1024;

struct MindHandle {
    llama_model * model = nullptr;
    llama_context * ctx_router = nullptr;
    llama_context * ctx_talk = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 2048;
    int n_batch = 512;
    int n_threads = 4;

    // The system prompt never changes between commands, so it is decoded once and kept
    // in the KV cache; each command rolls the cache back to it instead of paying for it again.
    uint64_t prefix_hash = 0;
    int prefix_tokens = 0;
    bool has_prefix = false;

    // What the last call actually paid for, so the app can show it instead of guessing.
    int last_reused = 0;
    int last_decoded = 0;

    // The split the app shows on the answer card: prompt prefill against answer generation.
    double last_prefill_ms = 0;
    double last_gen_ms = 0;
    int last_gen_tokens = 0;
};

std::string jstring_to_std(JNIEnv * env, jstring s) {
    if (s == nullptr) return std::string();
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? std::string(c) : std::string();
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

// Detokenise one token into out. Some tokens decode to multi-byte pieces, so grow on demand.
void append_piece(const llama_vocab * vocab, llama_token tok, std::string & out) {
    char buf[256];
    int n = llama_token_to_piece(vocab, tok, buf, (int) sizeof(buf), 0, false);
    if (n < 0) {
        std::vector<char> big((size_t) (-n) + 1);
        n = llama_token_to_piece(vocab, tok, big.data(), (int) big.size(), 0, false);
        if (n > 0) out.append(big.data(), (size_t) n);
    } else if (n > 0) {
        out.append(buf, (size_t) n);
    }
}

// Decode tokens at explicit positions. Logits are computed only for the last token of the
// prompt: with a 150k vocabulary, asking for every token's logits is what makes a 900-token
// prompt take minutes instead of seconds.
bool decode_tokens(llama_context * ctx, const std::vector<llama_token> & toks, int n_batch,
                   llama_pos pos0, bool logits_last) {
    for (size_t i = 0; i < toks.size(); ) {
        const int chunk = (int) std::min<size_t>((size_t) n_batch, toks.size() - i);
        llama_batch b = llama_batch_init(chunk, 0, 1);
        for (int k = 0; k < chunk; k++) {
            b.token[k] = toks[i + (size_t) k];
            b.pos[k] = pos0 + (llama_pos) (i + (size_t) k);
            b.n_seq_id[k] = 1;
            b.seq_id[k][0] = 0;
            b.logits[k] = 0;
        }
        b.n_tokens = chunk;
        if (logits_last && i + (size_t) chunk == toks.size()) b.logits[chunk - 1] = 1;
        const int rc = llama_decode(ctx, b);
        llama_batch_free(b);
        if (rc != 0) return false;
        i += (size_t) chunk;
    }
    return true;
}

bool tokenize_all(const llama_vocab * vocab, const std::string & text, std::vector<llama_token> & out) {
    int n = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, false, true);
    if (n < 0) n = -n;
    if (n == 0) { out.clear(); return true; }
    out.resize((size_t) n);
    const int got = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), out.data(), n, false, true);
    if (got < 0) return false;
    out.resize((size_t) got);
    return true;
}

uint64_t fnv1a(const std::string & text) {
    uint64_t hash = 1469598103934665603ULL;
    for (unsigned char c : text) { hash ^= c; hash *= 1099511628211ULL; }
    return hash;
}

llama_context * make_ctx(llama_model * model, int n_ctx, int n_threads) {
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) n_ctx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    cp.n_seq_max = 1;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
    cp.no_perf = true;
    return llama_init_from_model(model, cp);
}

// The talker's own KV, made on first use. If the phone cannot spare it we share the router
// context and lose the cached catalogue for that call rather than failing the command.
llama_context * talk_ctx(MindHandle * h) {
    if (h->ctx_talk != nullptr) return h->ctx_talk;
    h->ctx_talk = make_ctx(h->model, std::min(h->n_ctx, 1024), h->n_threads);
    return h->ctx_talk != nullptr ? h->ctx_talk : h->ctx_router;
}

llama_sampler * make_chain(const llama_vocab * vocab, const std::string & grammar,
                           float temp, int top_k, float top_p, int seed) {
    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    sp.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(sp);
    if (!grammar.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(vocab, grammar.c_str(), "root");
        if (g != nullptr) llama_sampler_chain_add(chain, g);
    }
    if (temp <= 0.01f) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
        if (top_k > 0) llama_sampler_chain_add(chain, llama_sampler_init_top_k(top_k));
        if (top_p > 0.0f && top_p < 1.0f) llama_sampler_chain_add(chain, llama_sampler_init_top_p(top_p, 1));
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(chain, llama_sampler_init_dist((uint32_t) seed));
    }
    return chain;
}

std::string sample_loop(llama_context * ctx, const llama_vocab * vocab, llama_sampler * chain, int max_tokens,
                        int * produced_out = nullptr) {
    std::string out;
    out.reserve(512);
    int produced = 0;
    while (produced < max_tokens) {
        const llama_token tok = llama_sampler_sample(chain, ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        append_piece(vocab, tok, out);
        produced++;
        llama_batch b = llama_batch_get_one((llama_token *) &tok, 1);
        if (llama_decode(ctx, b) != 0) break;
    }
    if (produced_out != nullptr) *produced_out = produced;
    return out;
}

// Keep the decoded catalogue on disk so the first command after a cold start does not pay
// for it again. Best effort: any failure just means the next command decodes it normally.
bool save_prefix_state(MindHandle * h, const std::string & path, const std::vector<llama_token> & toks) {
    if (path.empty() || toks.empty()) return false;
    const size_t written = llama_state_seq_save_file(h->ctx_router, path.c_str(), 0, toks.data(), toks.size());
    if (written == 0) { ::remove(path.c_str()); return false; }
    struct stat st;
    if (::stat(path.c_str(), &st) != 0 || st.st_size > PREFIX_STATE_MAX_BYTES) {
        ::remove(path.c_str());
        return false;
    }
    return true;
}

bool load_prefix_state(MindHandle * h, const std::string & path, const std::vector<llama_token> & toks,
                       uint64_t hash) {
    if (path.empty() || toks.empty()) return false;
    struct stat st;
    if (::stat(path.c_str(), &st) != 0 || st.st_size <= 0 || st.st_size > PREFIX_STATE_MAX_BYTES) return false;
    std::vector<llama_token> got(toks.size() + 8, 0);
    size_t n = 0;
    const size_t read = llama_state_seq_load_file(h->ctx_router, path.c_str(), 0, got.data(), got.size(), &n);
    if (read == 0 || n != toks.size()) return false;
    if (!std::equal(toks.begin(), toks.end(), got.begin())) return false;   // a different catalogue
    h->prefix_hash = hash;
    h->prefix_tokens = (int) toks.size();
    h->has_prefix = true;
    return true;
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeVersion(JNIEnv * env, jobject) {
    return env->NewStringUTF(llama_version());
}

JNIEXPORT jlong JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeLoadModel(
        JNIEnv * env, jobject, jstring jpath, jint threads, jint n_ctx) {
    const std::string path = jstring_to_std(env, jpath);
    if (path.empty()) return 0;

    llama_backend_init();

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;                       // Adreno 512 has no usable Vulkan path
    // Repacked CPU kernels: on an ARMv8.0 core without dotprod (the Snapdragon 660 in the
    // Note 7) llama.cpp picks the 4x8 Q4_0 kernels only when extra buffer types are allowed.
    // Turning them off silently drops back to the plain Q4_0 path.
    mp.use_extra_bufts = true;
    mp.check_tensors = false;
    mp.vocab_only = false;

    llama_model * model = llama_model_load_from_file(path.c_str(), mp);
    if (model == nullptr) return 0;

    llama_context * ctx = make_ctx(model, (int) n_ctx, (int) threads);
    if (ctx == nullptr) {
        llama_model_free(model);
        return 0;
    }

    auto * h = new MindHandle();
    h->model = model;
    h->ctx_router = ctx;
    h->vocab = llama_model_get_vocab(model);
    h->n_ctx = (int) llama_n_ctx(ctx);
    h->n_batch = (int) llama_n_batch(ctx);
    h->n_threads = (int) threads;
    if (h->n_batch <= 0) h->n_batch = 512;
    return (jlong) (intptr_t) h;
}

JNIEXPORT void JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeFreeModel(JNIEnv *, jobject, jlong handle) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr) return;
    if (h->ctx_talk) llama_free(h->ctx_talk);
    if (h->ctx_router) llama_free(h->ctx_router);
    if (h->model) llama_model_free(h->model);
    delete h;
}

JNIEXPORT jint JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeTokenCount(JNIEnv * env, jobject, jlong handle, jstring jtext) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr || h->vocab == nullptr) return 0;
    const std::string text = jstring_to_std(env, jtext);
    int n = llama_tokenize(h->vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, false, true);
    return n < 0 ? -n : n;
}

// The talker: a fresh prompt every call (system block, the command, sometimes a tool result),
// decoded in its own context so the router's cached catalogue stays where it is.
JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeGenerate(
        JNIEnv * env, jobject, jlong handle, jstring jprompt, jstring jgrammar,
        jint max_tokens, jfloat temp, jint top_k, jfloat top_p, jint seed) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr) return env->NewStringUTF("");

    llama_context * ctx = talk_ctx(h);
    if (ctx == nullptr) return env->NewStringUTF("");
    const int n_ctx = (int) llama_n_ctx(ctx);

    const std::string prompt = jstring_to_std(env, jprompt);
    const std::string grammar = jstring_to_std(env, jgrammar);

    std::vector<llama_token> tokens;
    if (!tokenize_all(h->vocab, prompt, tokens) || tokens.empty()) return env->NewStringUTF("");

    // keep room for the answer; drop the oldest tokens when the prompt is too long
    const int room = n_ctx - (int) max_tokens - 8;
    if (room > 0 && (int) tokens.size() > room) {
        tokens.erase(tokens.begin(), tokens.begin() + ((int) tokens.size() - room));
    }
    if ((int) tokens.size() >= n_ctx - 4) return env->NewStringUTF("");

    llama_memory_clear(llama_get_memory(ctx), true);
    // If the talker had to share the router's context, the catalogue is gone with it.
    if (ctx == h->ctx_router) h->has_prefix = false;
    h->last_reused = 0;
    h->last_decoded = (int) tokens.size();

    const auto t_prefill0 = std::chrono::steady_clock::now();
    if (!decode_tokens(ctx, tokens, h->n_batch, 0, true)) return env->NewStringUTF("");
    const auto t_prefill1 = std::chrono::steady_clock::now();

    int produced = 0;
    llama_sampler * chain = make_chain(h->vocab, grammar, temp, top_k, top_p, seed);
    const std::string out = sample_loop(ctx, h->vocab, chain, max_tokens, &produced);
    llama_sampler_free(chain);
    const auto t_gen1 = std::chrono::steady_clock::now();

    h->last_prefill_ms = std::chrono::duration<double, std::milli>(t_prefill1 - t_prefill0).count();
    h->last_gen_ms = std::chrono::duration<double, std::milli>(t_gen1 - t_prefill1).count();
    h->last_gen_tokens = produced;
    return env->NewStringUTF(out.c_str());
}

// The router: the catalogue prefix is decoded once and reused from the KV cache, so a command
// only pays for its own words. statePath is where that prefix is kept between sessions.
JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeGenerateCached(
        JNIEnv * env, jobject, jlong handle, jstring jprefix, jstring jrest, jstring jgrammar,
        jint max_tokens, jfloat temp, jint top_k, jfloat top_p, jint seed, jstring jstate_path) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr || h->ctx_router == nullptr) return env->NewStringUTF("");

    const std::string prefix = jstring_to_std(env, jprefix);
    const std::string rest = jstring_to_std(env, jrest);
    const std::string grammar = jstring_to_std(env, jgrammar);
    const std::string state_path = jstring_to_std(env, jstate_path);

    const uint64_t hash = fnv1a(prefix);

    std::vector<llama_token> pre_toks;
    std::vector<llama_token> rest_toks;
    if (!tokenize_all(h->vocab, prefix, pre_toks)) return env->NewStringUTF("");
    if (!tokenize_all(h->vocab, rest, rest_toks)) return env->NewStringUTF("");
    if (pre_toks.size() + rest_toks.size() + (size_t) max_tokens + 8 > (size_t) h->n_ctx) {
        return env->NewStringUTF("");
    }

    const auto t_prefill0 = std::chrono::steady_clock::now();
    if (h->has_prefix && h->prefix_hash == hash && h->prefix_tokens == (int) pre_toks.size()) {
        // Drop everything after the prefix and keep the prefix itself in the cache.
        llama_memory_seq_rm(llama_get_memory(h->ctx_router), 0, (llama_pos) h->prefix_tokens, -1);
        h->last_reused = h->prefix_tokens;
    } else {
        llama_memory_clear(llama_get_memory(h->ctx_router), true);
        h->has_prefix = false;
        if (!load_prefix_state(h, state_path, pre_toks, hash)) {
            if (!decode_tokens(h->ctx_router, pre_toks, h->n_batch, 0, false)) return env->NewStringUTF("");
            h->prefix_hash = hash;
            h->prefix_tokens = (int) pre_toks.size();
            h->has_prefix = true;
            save_prefix_state(h, state_path, pre_toks);
        }
        h->last_reused = 0;
    }
    h->last_decoded = (int) rest_toks.size();

    if (!rest_toks.empty() &&
        !decode_tokens(h->ctx_router, rest_toks, h->n_batch, (llama_pos) h->prefix_tokens, true)) {
        h->has_prefix = false;
        return env->NewStringUTF("");
    }

    const auto t_prefill1 = std::chrono::steady_clock::now();
    int produced = 0;
    llama_sampler * chain = make_chain(h->vocab, grammar, temp, top_k, top_p, seed);
    const std::string out = sample_loop(h->ctx_router, h->vocab, chain, max_tokens, &produced);
    llama_sampler_free(chain);
    const auto t_gen1 = std::chrono::steady_clock::now();

    h->last_prefill_ms = std::chrono::duration<double, std::milli>(t_prefill1 - t_prefill0).count();
    h->last_gen_ms = std::chrono::duration<double, std::milli>(t_gen1 - t_prefill1).count();
    h->last_gen_tokens = produced;
    return env->NewStringUTF(out.c_str());
}

// Warm the catalogue cache straight after the model loads, from the copy kept on disk.
JNIEXPORT jboolean JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeRestorePrefix(
        JNIEnv * env, jobject, jlong handle, jstring jprefix, jstring jstate_path) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr || h->ctx_router == nullptr) return JNI_FALSE;
    const std::string prefix = jstring_to_std(env, jprefix);
    const std::string state_path = jstring_to_std(env, jstate_path);
    std::vector<llama_token> pre_toks;
    if (!tokenize_all(h->vocab, prefix, pre_toks) || pre_toks.empty()) return JNI_FALSE;
    llama_memory_clear(llama_get_memory(h->ctx_router), true);
    h->has_prefix = false;
    const uint64_t hash = fnv1a(prefix);
    if (!load_prefix_state(h, state_path, pre_toks, hash)) return JNI_FALSE;
    h->last_reused = h->prefix_tokens;
    h->last_decoded = 0;
    return JNI_TRUE;
}

// "reused=704 decoded=12 prefix=704 talk=own" - the number the log shows after a command.
JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeStats(JNIEnv * env, jobject, jlong handle) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr) return env->NewStringUTF("");
    char buf[256];
    snprintf(buf, sizeof(buf),
             "reused=%d decoded=%d prefix=%d talk=%s prefill_ms=%.0f gen_ms=%.0f gen_tokens=%d",
             h->last_reused, h->last_decoded, h->prefix_tokens,
             h->ctx_talk != nullptr ? "own" : "shared",
             h->last_prefill_ms, h->last_gen_ms, h->last_gen_tokens);
    return env->NewStringUTF(buf);
}

}  // extern "C"

// SoulTerm X - on-device inference bridge (llama.cpp, CPU only).
// One model at a time: the handle owns the model, the context and the vocab.
#include <jni.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#include "llama.h"

namespace {

struct MindHandle {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 2048;
    int n_batch = 512;
    // The system prompt never changes between commands, so it is decoded once and kept
    // in the KV cache; each command rolls the cache back to it instead of paying for it again.
    uint64_t prefix_hash = 0;
    int prefix_tokens = 0;
    bool has_prefix = false;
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
    mp.use_extra_bufts = false;
    mp.check_tensors = false;
    mp.vocab_only = false;

    llama_model * model = llama_model_load_from_file(path.c_str(), mp);
    if (model == nullptr) return 0;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) n_ctx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.n_seq_max = 1;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
    cp.no_perf = true;

    llama_context * ctx = llama_init_from_model(model, cp);
    if (ctx == nullptr) {
        llama_model_free(model);
        return 0;
    }

    auto * h = new MindHandle();
    h->model = model;
    h->ctx = ctx;
    h->vocab = llama_model_get_vocab(model);
    h->n_ctx = (int) llama_n_ctx(ctx);
    h->n_batch = (int) llama_n_batch(ctx);
    if (h->n_batch <= 0) h->n_batch = 512;
    return (jlong) (intptr_t) h;
}

JNIEXPORT void JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeFreeModel(JNIEnv *, jobject, jlong handle) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr) return;
    if (h->ctx) llama_free(h->ctx);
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

// Greedy or sampled generation. grammar may be empty (no constraint).
JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeGenerate(
        JNIEnv * env, jobject, jlong handle, jstring jprompt, jstring jgrammar,
        jint max_tokens, jfloat temp, jint top_k, jfloat top_p, jint seed) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr || h->ctx == nullptr) return env->NewStringUTF("");

    const std::string prompt = jstring_to_std(env, jprompt);
    const std::string grammar = jstring_to_std(env, jgrammar);

    // tokenise
    int n_needed = llama_tokenize(h->vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, false, true);
    if (n_needed < 0) n_needed = -n_needed;
    if (n_needed == 0) return env->NewStringUTF("");
    std::vector<llama_token> tokens((size_t) n_needed);
    int n_tok = llama_tokenize(h->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n_needed, false, true);
    if (n_tok < 0) return env->NewStringUTF("");
    tokens.resize((size_t) n_tok);

    // keep room for the answer; drop the oldest tokens when the prompt is too long
    const int room = h->n_ctx - (int) max_tokens - 8;
    if (room > 0 && (int) tokens.size() > room) {
        tokens.erase(tokens.begin(), tokens.begin() + ((int) tokens.size() - room));
    }
    if ((int) tokens.size() >= h->n_ctx - 4) return env->NewStringUTF("");

    llama_memory_clear(llama_get_memory(h->ctx), true);

    // prompt in chunks of n_batch, logits only on the last token
    if (!decode_tokens(h->ctx, tokens, h->n_batch, 0, true)) return env->NewStringUTF("");

    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    sp.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(sp);
    if (!grammar.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(h->vocab, grammar.c_str(), "root");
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

    std::string out;
    out.reserve(1024);
    int produced = 0;
    while (produced < max_tokens) {
        const llama_token tok = llama_sampler_sample(chain, h->ctx, -1);
        if (llama_vocab_is_eog(h->vocab, tok)) break;
        // The grammar only advances when the chain is told what was accepted: without this
        // the grammar constraint does nothing and the model answers however it likes.
        llama_sampler_accept(chain, tok);
        append_piece(h->vocab, tok, out);
        produced++;
        llama_batch b = llama_batch_get_one((llama_token *) &tok, 1);
        if (llama_decode(h->ctx, b) != 0) break;
    }
    llama_sampler_free(chain);

    return env->NewStringUTF(out.c_str());
}

// Generation with a cached prompt prefix: the system prompt is decoded once, then every
// command after it costs only its own words.
JNIEXPORT jstring JNICALL
Java_com_soultechnologies_soultermx_mind_LlamaCpp_nativeGenerateCached(
        JNIEnv * env, jobject, jlong handle, jstring jprefix, jstring jrest, jstring jgrammar,
        jint max_tokens, jfloat temp, jint top_k, jfloat top_p, jint seed) {
    auto * h = (MindHandle *) (intptr_t) handle;
    if (h == nullptr || h->ctx == nullptr) return env->NewStringUTF("");

    const std::string prefix = jstring_to_std(env, jprefix);
    const std::string rest = jstring_to_std(env, jrest);
    const std::string grammar = jstring_to_std(env, jgrammar);

    uint64_t hash = 1469598103934665603ULL;
    for (unsigned char c : prefix) { hash ^= c; hash *= 1099511628211ULL; }

    std::vector<llama_token> pre_toks;
    std::vector<llama_token> rest_toks;
    if (!tokenize_all(h->vocab, prefix, pre_toks)) return env->NewStringUTF("");
    if (!tokenize_all(h->vocab, rest, rest_toks)) return env->NewStringUTF("");
    if (pre_toks.size() + rest_toks.size() + (size_t) max_tokens + 8 > (size_t) h->n_ctx) {
        return env->NewStringUTF("");
    }

    if (h->has_prefix && h->prefix_hash == hash && h->prefix_tokens == (int) pre_toks.size()) {
        // Drop everything after the prefix and keep the prefix itself in the cache.
        llama_memory_seq_rm(llama_get_memory(h->ctx), 0, (llama_pos) h->prefix_tokens, -1);
    } else {
        llama_memory_clear(llama_get_memory(h->ctx), true);
        if (!decode_tokens(h->ctx, pre_toks, h->n_batch, 0, false)) return env->NewStringUTF("");
        h->prefix_hash = hash;
        h->prefix_tokens = (int) pre_toks.size();
        h->has_prefix = true;
    }
    if (!rest_toks.empty() && !decode_tokens(h->ctx, rest_toks, h->n_batch, (llama_pos) h->prefix_tokens, true)) {
        return env->NewStringUTF("");
    }

    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    sp.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(sp);
    if (!grammar.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(h->vocab, grammar.c_str(), "root");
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

    std::string out;
    out.reserve(512);
    int produced = 0;
    while (produced < max_tokens) {
        const llama_token tok = llama_sampler_sample(chain, h->ctx, -1);
        if (llama_vocab_is_eog(h->vocab, tok)) break;
        // The grammar only advances when the chain is told what was accepted: without this
        // the grammar constraint does nothing and the model answers however it likes.
        llama_sampler_accept(chain, tok);
        append_piece(h->vocab, tok, out);
        produced++;
        llama_batch b = llama_batch_get_one((llama_token *) &tok, 1);
        if (llama_decode(h->ctx, b) != 0) break;
    }
    llama_sampler_free(chain);
    return env->NewStringUTF(out.c_str());
}

}  // extern "C"

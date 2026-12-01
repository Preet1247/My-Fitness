package org.openband.companion.core.privacy

/**
 * Whether and where the app may talk to a network. Lives in :core:privacy (not :core:network) so
 * the `offline` flavor, which must not depend on :core:network, can still show and persist it.
 */
enum class NetworkMode {
    /** Default. No request is ever sent. */
    OFFLINE,

    /** Requests are allowed only for explicitly allowed feature tags. */
    ONLINE,

    /** Only hosts on the local network (private/loopback address literals, `.local`/`.lan` names). */
    LOCAL_NETWORK,
}

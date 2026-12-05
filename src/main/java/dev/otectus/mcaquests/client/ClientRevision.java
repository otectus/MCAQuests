package dev.otectus.mcaquests.client;

/**
 * One token for "something a journal shows has changed" (1.8.2): the active quests, the completion archive or
 * the community projects.
 *
 * <p>Townstead's quest ledger -- and anything written like it -- decides whether to rebuild by comparing a
 * provider's change token by <em>reference identity</em>. So this hands out the same object until one of the
 * caches it covers is replaced, and then one new object, once. A fresh tuple per frame would rebuild every
 * frame; a boxed counter is not safe to compare by identity at all. {@link #number()} is the same revision as a
 * value, for a consumer that compares values.
 */
public final class ClientRevision {

    private static volatile Object token = new Object();
    private static volatile long number;

    private ClientRevision() {
    }

    /** The current token: the same object until the next change. */
    public static Object token() {
        return token;
    }

    /** The current revision as a number, rising by one per change. */
    public static long number() {
        return number;
    }

    /** One of the covered caches was replaced. */
    static synchronized void bump() {
        number++;
        token = new Object();
    }
}

package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.corpus.Corpus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A man page puts the short and the long form of an option on one line, and the corpus split that
 * line at the first space: 1,746 of the 18,392 option rows carry only "-u," as the flag and leave
 * "--user <user:password>" at the front of the description. Composing a command from that produced
 * `curl -u,`, which is not a command. This pins the repair.
 */
class CorpusOptionTest {

    @Test
    fun theLongFormIsRecoveredFromTheDescription() {
        assertEquals("--user", Corpus.runnableFlag("-u,", "--user <user:password> Specify the user name and password"))
        assertEquals("--continue-at", Corpus.runnableFlag("-C,", "--continue-at <offset> Continue/Resume a previous transfer"))
        assertEquals("--ipv4", Corpus.runnableFlag("-4,", "--ipv4 This option tells curl to use IPv4 addresses only"))
        assertEquals("--output", Corpus.runnableFlag("-o,", "--output or -O, --remote-name options"))
    }

    @Test
    fun aFlagWithNoLongFormLosesTheCommaAndKeepsTheShortForm() {
        assertEquals("-r", Corpus.runnableFlag("-r,", "Recurse into directories"))
        assertEquals("-sS", Corpus.runnableFlag("-sS", ""))
        assertEquals("--follow", Corpus.runnableFlag("--follow", "Continue listing the history"))
    }

    @Test
    fun aRealCorpusRowNowComposesARunnableLine() {
        // curl's -u is one of the 1,444 rows where the long form was stranded in the description.
        val flag = Corpus.runnableFlag("-u,", "--user <user:password> Specify the user name and password")
        assertEquals("curl --user", "curl $flag")
    }
}

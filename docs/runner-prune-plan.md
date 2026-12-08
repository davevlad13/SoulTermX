# Runner results: the prune, as a plan

The app reads `results/<job_id>.json` from the `results` branch of `soul-technologies/SoulTermX-Runner`.
Nothing prunes that branch today, so it grows forever, one small file per job.

This is the plan for the workflow change in **that** repo, not this one. It is written down here so
it is not only in a conversation. It has not been implemented: there is no local clone of the runner
repo in this workspace, and the change must be made and tested there.

## The rule

Keep the newest 20 result files, and **only delete files older than 24 hours**, and never delete the
`job_id` of the run doing the pruning.

Both conditions, not either. "Newest 20" alone can delete a result the app is still polling: a burst
of jobs would push a fresh file past 20 before the app reads it, and a tool that loses its own answer
is worse than one that fails loudly. Age plus count means a file the app could still be waiting on is
always kept, because it is fresh by definition.

## Shape of the change

1. A step at the end of `remote-exec.yml`, on the `results` branch, after the result file is committed.
2. List `results/*.json` sorted newest first. Skip the first 20. Skip the current `inputs.job_id`.
   Skip anything modified in the last 24 hours. Delete what is left, commit, push.
3. If the delete step itself fails, the job must still have published its result first: the prune runs
   after the commit, never before, and its failure must not fail the job.

## What the app does about a missing result

Nothing extra, by design: if the file is genuinely gone, the poll ends at the deadline and the app
answers either "still running, job X" or "the run ended without publishing a result" with the run URL.
A lost answer fails loudly; it never comes back as an empty success.

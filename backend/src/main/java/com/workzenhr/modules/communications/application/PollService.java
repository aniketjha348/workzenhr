package com.workzenhr.modules.communications.application;

/**
 * Polls domain operations - interface mirroring
 * services/poll.service.server.ts (poll-query / poll-lifecycle / poll-vote;
 * implementation is a later wave). Visibility: ALL, or DEPARTMENT targeting
 * the caller's department. One vote per user per poll; re-voting changes the
 * vote. DELETE is a soft delete retaining options and votes.
 */
public interface PollService {

    /** GET /polls - visible polls (max 50) with live option counts and the caller's own vote. */
    PollListResponse listPolls(PollActorContext ctx);

    /** Single visible poll with live option counts and the caller's own vote (service-level read; TS has no single-poll GET route). */
    PollResponse getPoll(PollActorContext ctx, String id);

    /** POST /polls - create poll + options atomically (polls:manage). */
    PollResponse createPoll(PollActorContext ctx, CreatePollRequest request);

    /** PATCH /polls/{id} - { action: close|reopen } flips the voting window (polls:manage). */
    PollResponse patchPoll(PollActorContext ctx, String id, PatchPollRequest request);

    /** DELETE /polls/{id} - soft delete, votes retained for audit (polls:manage). */
    DeleteResponse deletePoll(PollActorContext ctx, String id);

    /** POST /polls/{id}/vote - cast or change the caller's vote (polls:vote, poll OPEN and not past closesAt). */
    PollResponse votePoll(PollActorContext ctx, String id, VotePollRequest request);
}

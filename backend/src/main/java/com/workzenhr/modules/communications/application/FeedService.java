package com.workzenhr.modules.communications.application;

/** Employee engagement home feed: social posts, reactions, greetings and pinned announcements. */
public interface FeedService {

    /** GET /feed - visible pinned announcements, greetings and a page of social posts. */
    FeedResponse getFeed(FeedActorContext ctx, Integer page, Integer pageSize);

    /** POST /feed/posts - publish a tenant-scoped social post. */
    FeedPostDTO createPost(FeedActorContext ctx, CreateFeedPostRequest request);

    /** POST /feed/posts/{postId}/reactions - toggle one emoji and return the updated post. */
    FeedPostDTO toggleReaction(FeedActorContext ctx, String postId, ToggleReactionRequest request);

    /** DELETE /feed/posts/{postId} - soft delete by author or announcements:write. */
    DeleteResponse deletePost(FeedActorContext ctx, String postId);

    /** PATCH /feed/settings - toggle birthday/anniversary greeting cards (announcements:write). */
    FeedSettingsResponse updateSettings(FeedActorContext ctx, UpdateFeedSettingsRequest request);
}

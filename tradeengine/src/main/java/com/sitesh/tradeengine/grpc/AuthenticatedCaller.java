package com.sitesh.tradeengine.grpc;

import io.grpc.Context;
import io.grpc.Status;

public final class AuthenticatedCaller {

	public static final Context.Key<String> USER_ID = Context.key("authenticated-user-id");

	private AuthenticatedCaller() {
	}

	public static String requireUserId() {
		String userId = USER_ID.get();
		if (userId == null || userId.isBlank()) {
			throw Status.UNAUTHENTICATED
					.withDescription("an authenticated caller identity is required")
					.asRuntimeException();
		}
		return userId;
	}
}
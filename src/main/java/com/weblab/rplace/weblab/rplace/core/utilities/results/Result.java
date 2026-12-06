package com.weblab.rplace.weblab.rplace.core.utilities.results;

import com.fasterxml.jackson.annotation.JsonInclude;

public class Result {
	private boolean success;
	private String message;
	private String code;
	
	public boolean isSuccess() {
		return success;
	}
	
	public String getMessage() {
		return message;
	}

	/**
	 * Why a request failed, for a program to read (ErrorCodes): {"success":false,"message":...,"code":"login_link_invalid"}.
	 * The message is for people and may change; the code does not. Left out of the JSON when there is none.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public String getCode() {
		return code;
	}
	
	public Result(boolean success, String message) {
		this.success = success;
		this.message = message;
	}
	
	public Result(boolean success) {
		this.success = success;
	}

	public Result(boolean success, String message, String code) {
		this.success = success;
		this.message = message;
		this.code = code;
	}
}

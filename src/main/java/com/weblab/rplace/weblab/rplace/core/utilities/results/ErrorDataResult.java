package com.weblab.rplace.weblab.rplace.core.utilities.results;

public class ErrorDataResult<T> extends DataResult<T> {

	public ErrorDataResult(T data, String message) {
		super(data, false, message);
		
	}
	
	public ErrorDataResult(T data) {
		super(data, false);
	}
	
	public ErrorDataResult(String message) {
		super(null, false, message);
	}
	
	private ErrorDataResult(String message, String code, boolean coded) {
		super(null, false, message, code);
	}

	// A factory, not a constructor: next to ErrorDataResult(T data, String message), a (String, String)
	// constructor would take new ErrorDataResult<>(null, message) and lose the message.
	public static <T> ErrorDataResult<T> withCode(String message, String code) {
		return new ErrorDataResult<>(message, code, true);
	}

	public ErrorDataResult() {
		super(null, false);
	}

	
}

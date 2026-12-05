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
	
	public ErrorDataResult(String message, String code) {
		super(null, false, message, code);
	}

	public ErrorDataResult() {
		super(null, false);
	}

	
}

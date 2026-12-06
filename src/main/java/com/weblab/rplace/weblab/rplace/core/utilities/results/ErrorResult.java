package com.weblab.rplace.weblab.rplace.core.utilities.results;

public class ErrorResult extends Result {

	public ErrorResult(String message) {
		super(false, message);
		
	}
	
	public ErrorResult(String message, String code) {
		super(false, message, code);
	}

	public ErrorResult() {
		super(false);
	}

}

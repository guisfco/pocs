package com.guisfco.helloworld;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

@Component
public class HelloWorldTool {

    @McpTool(name = "helloWorld", description = "Returns a hello world greeting")
    public String helloWorld() {
        return "Hello, world!";
    }
}

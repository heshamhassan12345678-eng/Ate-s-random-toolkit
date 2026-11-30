package com.accessibilitygiver;

// Runs inside a Shizuku-started process with shell (or root) privileges.
interface IUserService {
    // Reserved transaction code that Shizuku uses to stop the service.
    void destroy() = 16777114;

    // Runs a command (no shell, so no quoting issues) and returns its output.
    // Throws IllegalStateException if it exits with a non-zero code.
    String exec(in String[] command) = 1;
}

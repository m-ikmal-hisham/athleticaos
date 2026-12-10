import { z } from 'zod';

// Disable Zod JIT compilation (new Function) for Content-Security-Policy compliance.
z.config({ jitless: true });

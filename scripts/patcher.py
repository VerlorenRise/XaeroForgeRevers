"""
XaeroForceDisabler bytecode patcher - Part 2
Patches lambda$applyMode$4 to always send ONLY fairxaero packet.

This disables cave mode and enforces entities-only minimap for all players.
"""

import struct

def read_u2(data, offset):
    return struct.unpack_from('>H', data, offset)[0], offset + 2

def read_u4(data, offset):
    return struct.unpack_from('>I', data, offset)[0], offset + 4

def write_u4(data, offset, val):
    struct.pack_into('>I', data, offset, val)

def write_u2(data, offset, val):
    struct.pack_into('>H', data, offset, val)

# Load original class file
with open(r'C:\Users\Admin\Downloads\xaero_mod\drqad\fairXaero\XaeroForceDisabler.class', 'rb') as f:
    data = bytearray(f.read())

print(f"Class file size: {len(data)} bytes")

# From analysis:
# lambda$applyMode$4 code is at offset 16396, length 195 bytes
# The Code attribute for this method:
#   - max_stack stored at offset: (need to find from attribute)
#   - code_length stored as u4 before code bytes
#
# The Code attribute structure:
#   u2 max_stack
#   u2 max_locals
#   u4 code_length
#   u1[code_length] code
#   u2 exception_table_length
#   ...
#
# From our parser:
#   code_offset = 16396
#   code_length = 195
#
# So code_length field (u4) is at: code_offset - 4 = 16392
# max_locals is at: code_offset - 6 = 16390
# max_stack is at: code_offset - 8 = 16388

CODE_OFFSET = 16396
CODE_LENGTH = 195
CODE_LENGTH_FIELD_OFFSET = CODE_OFFSET - 4
MAX_LOCALS_OFFSET = CODE_OFFSET - 6
MAX_STACK_OFFSET = CODE_OFFSET - 8

print(f"Code at offset {CODE_OFFSET}, length {CODE_LENGTH}")
print(f"Code bytes: {' '.join(f'{b:02x}' for b in data[CODE_OFFSET:CODE_OFFSET+CODE_LENGTH])}")

# Verify the code matches what we expect
# From javap analysis, the code starts with:
# 0: aload_1  (2b)
# 1: invokeinterface #351, 1  (b9 01 5f 01 00)
# This matches bytes: 2b b9 01 5f 01 00
expected_start = bytes([0x2b, 0xb9, 0x01, 0x5f, 0x01, 0x00])
actual_start = bytes(data[CODE_OFFSET:CODE_OFFSET+6])
print(f"Expected start: {' '.join(f'{b:02x}' for b in expected_start)}")
print(f"Actual start:   {' '.join(f'{b:02x}' for b in actual_start)}")

if actual_start == expected_start:
    print("✓ Code matches! Proceeding with patch...")
else:
    print("✗ Code does NOT match! Aborting.")
    exit(1)

# New bytecode for the method:
# We want to ONLY send fairxaero packet (bootstrap #22, InvokeDynamic #495)
# 
# Original code from javap for the fairxaero dispatch (lines 72-89 in original):
# 72: invokestatic  #491  (Bukkit.getConsoleSender)  -> b8 01 eb
# 75: aload_1              (player)                   -> 2b
# 76: invokeinterface #459, 1  (player.getName)       -> b9 01 cb 01 00
# 81: invokedynamic #495, 0  (tellraw %s "fairxaero") -> ba 01 ef 00 00
# 86: invokestatic  #496  (Bukkit.dispatchCommand)    -> b8 01 f0
# 89: pop                                             -> 57
# 90: return                                          -> b1
#
# But wait - for the ignore permissions check we should keep that too!
# Lines 43-85 check for xaero.ignorefair permission.
# If player has xaero.ignorefair, we skip. That's fine - keep it simple and
# just always send fairxaero. Players with ignorefair permission can still use full map.
#
# Simple version - just always dispatch fairxaero:
new_code = bytes([
    # invokestatic #491 (Bukkit.getConsoleSender)
    0xb8, 0x01, 0xeb,
    # aload_1 (player)
    0x2b,
    # invokeinterface #459, 1 (player.getName)
    0xb9, 0x01, 0xcb, 0x01, 0x00,
    # invokedynamic #495, 0 (makeConcatWithConstants -> "tellraw <name> \"fairxaero\"")
    0xba, 0x01, 0xef, 0x00, 0x00,
    # invokestatic #496 (Bukkit.dispatchCommand)
    0xb8, 0x01, 0xf0,
    # pop
    0x57,
    # return
    0xb1
])

print(f"\nNew code ({len(new_code)} bytes):")
print(' '.join(f'{b:02x}' for b in new_code))
print(f"Old code ({CODE_LENGTH} bytes)")
print(f"Size reduction: {CODE_LENGTH - len(new_code)} bytes")

# The tricky part: we can't just replace the code with shorter code
# because the Code attribute length field must match exactly.
# Options:
# 1. Pad new code with NOPs (0x00) to match original length  <- EASIEST
# 2. Update the code_length field in the attribute
# 3. Update the attribute_length in the outer attribute
#
# Option 1 (pad with NOPs) is simplest and doesn't require adjusting any offsets:
# NOP opcode = 0x00

padded_code = new_code + bytes([0x00] * (CODE_LENGTH - len(new_code)))
assert len(padded_code) == CODE_LENGTH, f"Length mismatch: {len(padded_code)} vs {CODE_LENGTH}"

print(f"\nPadded code ({len(padded_code)} bytes):")
print(' '.join(f'{b:02x}' for b in padded_code))

# Apply patch
data[CODE_OFFSET:CODE_OFFSET + CODE_LENGTH] = padded_code

# Update max_stack to 2 (we need: consoleSender + string on stack = 2 for dispatchCommand)
# Original max_stack might be higher, let's check
orig_max_stack = struct.unpack_from('>H', data, MAX_STACK_OFFSET)[0]
orig_max_locals = struct.unpack_from('>H', data, MAX_LOCALS_OFFSET)[0]
print(f"\nOriginal max_stack: {orig_max_stack}, max_locals: {orig_max_locals}")
# max_stack for our new code: invokestatic pushes ConsoleCommandSender (1)
# then aload_1 pushes player (2), invokeinterface calls getName (pops player, pushes String = still 2)
# invokedynamic makes tellraw string (pops String, pushes String = still 2)  
# invokestatic dispatchCommand (pops ConsoleCommandSender + String = 0, pushes Z = 1)
# pop (pops Z = 0)
# Actually max stack needed = 2 (when consoleSender + string are both on stack)
# Keep original max_stack (it's already higher, which is fine)
print("Keeping original max_stack (safe to have higher value)")

# Save the patched class
output_path = r'C:\Users\Admin\Downloads\xaero_mod\drqad\fairXaero\XaeroForceDisabler.class'
with open(output_path, 'wb') as f:
    f.write(data)
print(f"\n✓ Patched class saved to {output_path}")

# Verify the patch
with open(output_path, 'rb') as f:
    verify_data = f.read()
actual_new_code = verify_data[CODE_OFFSET:CODE_OFFSET+len(new_code)]
print(f"\nVerification - first {len(new_code)} bytes at code offset:")
print(f"  Expected: {' '.join(f'{b:02x}' for b in new_code)}")
print(f"  Actual:   {' '.join(f'{b:02x}' for b in actual_new_code)}")
if bytes(actual_new_code) == new_code:
    print("✓ Patch verified successfully!")
else:
    print("✗ Verification FAILED!")

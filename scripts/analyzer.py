"""
XaeroForceDisabler bytecode patcher
Goal: Force fair-mode (entities-only, cave mode disabled) for all players always.

The lambda$applyMode$4 method currently:
- Checks finalDisable (arg2), finalFair (arg3), isNether, globalFair
- Sends different tellraw packets based on config

We want it to ALWAYS send:
  tellraw <playerName> "fairxaero"
  (Bootstrap Method #22: `tellraw \u0001 "fairxaero"`)

Strategy: Replace the method body with minimal code:
  - Load console sender
  - Load player name
  - Build command string via InvokeDynamic #22
  - Dispatch command
  - Return

The key InvokeDynamic #22 in original:
  invokedynamic #495, 0  // InvokeDynamic #22:makeConcatWithConstants

We need to find the exact bytecode offset of lambda$applyMode$4 in the class file and
replace its Code attribute with simplified bytecode.

Actually, the safest approach: replace the method body bytecode bytes.

Let's analyze the class file structure to find the method.
"""

import struct

def read_u1(data, offset):
    return data[offset], offset + 1

def read_u2(data, offset):
    val = struct.unpack_from('>H', data, offset)[0]
    return val, offset + 2

def read_u4(data, offset):
    val = struct.unpack_from('>I', data, offset)[0]
    return val, offset + 4

def write_u2(data, offset, val):
    struct.pack_into('>H', data, offset, val)

def write_u4(data, offset, val):
    struct.pack_into('>I', data, offset, val)

class ClassFile:
    def __init__(self, filename):
        with open(filename, 'rb') as f:
            self.data = bytearray(f.read())
        self.parse()
    
    def parse(self):
        offset = 0
        # Magic
        magic = struct.unpack_from('>I', self.data, offset)[0]
        assert magic == 0xCAFEBABE, f"Not a class file: {magic:08x}"
        offset += 4
        
        # Minor, major version
        self.minor_version, offset = read_u2(self.data, offset)
        self.major_version, offset = read_u2(self.data, offset)
        print(f"Class file version: {self.major_version}.{self.minor_version}")
        
        # Constant pool
        cp_count, offset = read_u2(self.data, offset)
        self.cp_start = offset
        self.cp_count = cp_count
        print(f"Constant pool count: {cp_count}")
        
        # Parse constant pool to find string indices
        self.constants = []
        self.constants.append(None)  # index 0 is unused
        
        i = 1
        while i < cp_count:
            tag, offset = read_u1(self.data, offset)
            if tag == 1:  # Utf8
                length, offset = read_u2(self.data, offset)
                s = self.data[offset:offset+length].decode('utf-8', errors='replace')
                self.constants.append(('Utf8', s, offset - 3, length))
                offset += length
            elif tag == 7:  # Class
                idx, offset = read_u2(self.data, offset)
                self.constants.append(('Class', idx))
            elif tag == 8:  # String
                idx, offset = read_u2(self.data, offset)
                self.constants.append(('String', idx))
            elif tag in (9, 10, 11):  # Fieldref, Methodref, InterfaceMethodref
                c1, offset = read_u2(self.data, offset)
                c2, offset = read_u2(self.data, offset)
                names = {9: 'Fieldref', 10: 'Methodref', 11: 'InterfaceMethodref'}
                self.constants.append((names[tag], c1, c2))
            elif tag == 12:  # NameAndType
                c1, offset = read_u2(self.data, offset)
                c2, offset = read_u2(self.data, offset)
                self.constants.append(('NameAndType', c1, c2))
            elif tag == 15:  # MethodHandle
                ref_kind, offset = read_u1(self.data, offset)
                ref_idx, offset = read_u2(self.data, offset)
                self.constants.append(('MethodHandle', ref_kind, ref_idx))
            elif tag == 16:  # MethodType
                desc_idx, offset = read_u2(self.data, offset)
                self.constants.append(('MethodType', desc_idx))
            elif tag == 17:  # Dynamic
                bsm_idx, offset = read_u2(self.data, offset)
                nat_idx, offset = read_u2(self.data, offset)
                self.constants.append(('Dynamic', bsm_idx, nat_idx))
            elif tag == 18:  # InvokeDynamic
                bsm_idx, offset = read_u2(self.data, offset)
                nat_idx, offset = read_u2(self.data, offset)
                self.constants.append(('InvokeDynamic', bsm_idx, nat_idx))
            elif tag == 19:  # Module
                idx, offset = read_u2(self.data, offset)
                self.constants.append(('Module', idx))
            elif tag == 20:  # Package
                idx, offset = read_u2(self.data, offset)
                self.constants.append(('Package', idx))
            elif tag in (3, 4):  # Integer, Float
                val, offset = read_u4(self.data, offset)
                self.constants.append(('IntFloat', val))
            elif tag in (5, 6):  # Long, Double (takes 2 entries)
                val = struct.unpack_from('>Q', self.data, offset)[0]
                offset += 8
                self.constants.append(('LongDouble', val))
                self.constants.append(None)  # placeholder for second slot
                i += 1
            else:
                print(f"Unknown tag {tag} at offset {offset-1}, index {i}")
                raise ValueError(f"Unknown constant pool tag: {tag}")
            i += 1
        
        self.after_cp_offset = offset
        print(f"Constant pool ends at offset: {offset}")
        
        # Access flags, this_class, super_class, interfaces
        self.access_flags, offset = read_u2(self.data, offset)
        self.this_class, offset = read_u2(self.data, offset)
        self.super_class, offset = read_u2(self.data, offset)
        interfaces_count, offset = read_u2(self.data, offset)
        offset += interfaces_count * 2
        
        # Fields
        fields_count, offset = read_u2(self.data, offset)
        for _ in range(fields_count):
            offset = self.skip_member(offset)
        
        # Methods - this is what we care about
        methods_count, offset = read_u2(self.data, offset)
        print(f"Methods count: {methods_count}")
        
        self.methods = []
        for i in range(methods_count):
            method_start = offset
            access_flags, offset = read_u2(self.data, offset)
            name_idx, offset = read_u2(self.data, offset)
            desc_idx, offset = read_u2(self.data, offset)
            attrs_count, offset = read_u2(self.data, offset)
            
            name = self.get_utf8(name_idx)
            desc = self.get_utf8(desc_idx)
            
            code_attr_offset = None
            code_length_offset = None
            code_offset = None
            code_length = None
            max_stack_offset = None
            max_locals_offset = None
            
            for _ in range(attrs_count):
                attr_name_idx, offset = read_u2(self.data, offset)
                attr_len, offset = read_u4(self.data, offset)
                attr_name = self.get_utf8(attr_name_idx)
                
                if attr_name == 'Code':
                    code_attr_offset = offset - 6  # start of attribute
                    code_length_offset = offset - 4  # the u4 length
                    max_stack_offset = offset
                    max_stack, offset = read_u2(self.data, offset)
                    max_locals_offset = offset
                    max_locals, offset = read_u2(self.data, offset)
                    code_len, offset = read_u4(self.data, offset)
                    code_offset = offset
                    code_length = code_len
                    offset += code_len
                    # Skip exception table and other sub-attributes
                    exc_count, offset = read_u2(self.data, offset)
                    offset += exc_count * 8
                    sub_attrs_count, offset = read_u2(self.data, offset)
                    for _ in range(sub_attrs_count):
                        _, offset = read_u2(self.data, offset)
                        sub_len, offset = read_u4(self.data, offset)
                        offset += sub_len
                else:
                    offset += attr_len
            
            method_info = {
                'name': name,
                'desc': desc,
                'access_flags': access_flags,
                'code_attr_offset': code_attr_offset,
                'code_length_offset': code_length_offset,
                'code_offset': code_offset,
                'code_length': code_length,
                'max_stack_offset': max_stack_offset,
                'max_locals_offset': max_locals_offset,
            }
            self.methods.append(method_info)
            
            if 'applyMode' in name:
                print(f"Method: {name}{desc}")
                print(f"  code_offset: {code_offset}, code_length: {code_length}")
        
        return offset
    
    def skip_member(self, offset):
        offset += 6  # access_flags + name_index + descriptor_index
        attrs_count, offset = read_u2(self.data, offset)
        for _ in range(attrs_count):
            offset += 2  # attr name index
            attr_len, offset = read_u4(self.data, offset)
            offset += attr_len
        return offset
    
    def get_utf8(self, idx):
        c = self.constants[idx]
        if c and c[0] == 'Utf8':
            return c[1]
        return f'<cp#{idx}>'
    
    def find_method(self, name_part):
        for m in self.methods:
            if name_part in m['name']:
                return m
        return None
    
    def get_code_bytes(self, method):
        start = method['code_offset']
        length = method['code_length']
        return bytes(self.data[start:start+length])
    
    def save(self, filename):
        with open(filename, 'wb') as f:
            f.write(self.data)
        print(f"Saved to {filename}")


# Load the class file
cf = ClassFile(r'C:\Users\Admin\Downloads\xaero_mod\drqad\fairXaero\XaeroForceDisabler.class')

# Find all methods with applyMode
print("\nAll methods:")
for m in cf.methods:
    if m['code_offset']:
        print(f"  {m['name']}{m['desc']} - code at {m['code_offset']}, len={m['code_length']}")
    else:
        print(f"  {m['name']}{m['desc']} - abstract/native")

# Find the lambda$applyMode method
apply_mode_lambda = cf.find_method('lambda$applyMode')
if apply_mode_lambda:
    print(f"\nFound: {apply_mode_lambda['name']}")
    code = cf.get_code_bytes(apply_mode_lambda)
    print(f"Code bytes ({len(code)} bytes):")
    print(' '.join(f'{b:02x}' for b in code))
else:
    print("lambda$applyMode not found!")

# Also show the constant pool entries related to InvokeDynamic
print("\nInvokeDynamic entries:")
for i, c in enumerate(cf.constants):
    if c and c[0] == 'InvokeDynamic':
        print(f"  #{i}: InvokeDynamic bsm={c[1]}, nat={c[2]}")

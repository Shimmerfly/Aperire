import sys
import os
import glob
from google.protobuf import json_format
import keep_radius_pb2


def convert_pb_to_json(input_pb_path, output_json_path):
    bundle = keep_radius_pb2.BlastRadiusContainer()

    try:
        with open(input_pb_path, "rb") as pb_file:
            binary_data = pb_file.read()
    except Exception as e:
        print(f"Error reading file {input_pb_path}: {e}", file=sys.stderr)
        return False

    try:
        bundle.ParseFromString(binary_data)
    except Exception as e:
        print(f"Error parsing protobuf: {e}", file=sys.stderr)
        return False

    try:
        os.makedirs(os.path.dirname(os.path.abspath(output_json_path)), exist_ok=True)
        json_string = json_format.MessageToJson(
            bundle,
            always_print_fields_with_no_presence=True,
            preserving_proto_field_name=True,
            indent=4,
        )
        with open(output_json_path, "w", encoding="utf-8") as json_file:
            json_file.write(json_string)
        return True
    except Exception as e:
        print(f"Error writing JSON: {e}", file=sys.stderr)
        return False


if __name__ == "__main__":
    input_pb = sys.argv[1] if len(sys.argv) > 1 else None
    if not input_pb:
        pb_files = glob.glob("app/build/reports/r8/*.pb") + glob.glob("tmp/r8analysis/*.pb")
        if not pb_files:
            print("Error: No .pb file found in app/build/reports/r8 or tmp/r8analysis", file=sys.stderr)
            sys.exit(1)
        input_pb = sorted(pb_files)[-1]
    output_json = sys.argv[2] if len(sys.argv) > 2 else "tmp/r8analysis/keepruleradius.json"
    sys.exit(0 if convert_pb_to_json(input_pb, output_json) else 1)

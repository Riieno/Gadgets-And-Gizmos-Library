"""Run the real consumer GUI suites with explicit optional-mod runtime classpaths."""

import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--main', type=Path, required=True)
    parser.add_argument('--standalone', type=Path, required=True)
    parser.add_argument('--mods', type=Path, required=True)
    parser.add_argument('--java-home', type=Path, required=True)
    parser.add_argument('--profile', action='append', default=[])
    parser.add_argument('--neoforge')
    args = parser.parse_args()
    for path in (args.main, args.standalone, args.mods, args.java_home):
        if not path.is_dir():
            parser.error(f'Directory does not exist: {path}')
    files = {
        'create': 'create-1.21.1-6.0.10.jar',
        'sable': 'sable-neoforge-1.21.1-2.0.6.jar',
        'aero': 'create-aeronautics-bundled-1.21.1-1.3.2.jar',
        'cc': 'cc-tweaked-1.21.1-forge-1.120.2.jar',
        'synaxis': 'synaxis-1.5.0.jar',
        'schematic': 'sable-photomancy-1.0.1.jar',
        'ldlib': 'ldlib2-neoforge-1.21.1-2.2.46.a-all.jar',
        'computed': 'computed-1.0.0.jar',
        'flight': 'create_flight_control-neoforge-0.8.3.jar',
        'gecko': 'geckolib-neoforge-1.21.1-4.9.3.jar',
        'touys': 'touys-neoforge-1.21.1-1.1.0.jar',
    }
    core = ['create', 'sable', 'aero']
    profiles = []
    for label, mods in [('vanilla', []), ('sable', ['sable']), ('create', ['create']),
                        ('create-sable', ['create', 'sable']), ('simulated', ['create', 'sable', 'simulated']), ('aero', core)]:
        for cc in (False, True):
            profiles.append((label + ('-cc' if cc else ''), args.standalone, mods + (['cc'] if cc else []), False))
    for owner, repo, both in [('main', args.main, False), ('both', args.standalone, True)]:
        for cc in (False, True):
            profiles.append((owner + ('-cc' if cc else ''), repo, core + (['cc'] if cc else []), both))
    extras = ['cc', 'synaxis', 'schematic', 'ldlib', 'computed', 'flight', 'gecko', 'touys']
    for owner, repo, both in [('standalone', args.standalone, False), ('main', args.main, False), ('both', args.standalone, True)]:
        profiles.append((owner + '-integrations', repo, core + extras, both))
    selected = [p for p in profiles if not args.profile or p[0] in args.profile]
    if not selected or set(args.profile) - {p[0] for p in profiles}:
        parser.error('Unknown profile; choose: ' + ', '.join(p[0] for p in profiles))
    env = dict(os.environ, JAVA_HOME=str(args.java_home), PYTHONUTF8='1')
    out = args.standalone / 'build/gui-validation'
    report = out / 'matrix-results.json'
    results = json.loads(report.read_text(encoding='utf-8')) if report.is_file() else []
    if any('simulated' in profile[2] for profile in selected):
        simulated = out / 'runtime/simulated.jar'
        simulated.parent.mkdir(parents=True, exist_ok=True)
        with ZipFile(args.mods / files['aero']) as bundle:
            entry = next(name for name in bundle.namelist() if '/dev.simulated_team.simulated.' in name and name.endswith('.jar'))
            simulated.write_bytes(bundle.read(entry))
        files['simulated'] = str(simulated)
    fixture = out / 'fixture/world'
    if not (fixture / 'level.dat').is_file():
        parser.error('Run runGuiValidationServer -Pgui_validation_profile=fixture -Pgui_validation_jars= first')
    for name, repo, keys, both in selected:
        run_name = name + ('-nf' + args.neoforge if args.neoforge else '')
        jars = [args.mods / files[key] for key in keys]
        for jar in jars:
            if not jar.is_file():
                parser.error(f'Missing runtime JAR: {jar}')
        directory = repo / 'build/gui-validation' / run_name
        world = directory / 'saves/GuiValidation'
        validation_root = (repo / 'build/gui-validation').resolve()
        if not directory.resolve().is_relative_to(validation_root) or not world.resolve().is_relative_to(directory.resolve()):
            raise RuntimeError('Validation world escaped its generated run directory: ' + str(world))
        if world.exists():
            shutil.rmtree(world)
        shutil.copytree(fixture, world)
        coverage = directory / 'modal-coverage.tsv'
        coverage.unlink(missing_ok=True)
        command = [str(repo / 'gradlew.bat'), 'runGuiValidationClient', '--console=plain', '-x', 'buildLibrary',
                   '-Pgui_validation_profile=' + run_name, '-Pgui_validation_jars=' + ','.join(str(jar) for jar in jars),
                   '-Pgui_validation_create=' + str('create' in keys).lower()]
        if both:
            command.append('-Pvalidation_main_jar=' + str(args.main / 'build/libs/gadgets-and-gizmos-2.0.4.jar'))
        if args.neoforge:
            command.append('-Pneoforge_version=' + args.neoforge)
        log = out / (run_name + '-gradle.log')
        print('START ' + name, flush=True)
        with log.open('w', encoding='utf-8') as stream:
            process = subprocess.run(command, cwd=repo, env=env, stdout=stream, stderr=subprocess.STDOUT, timeout=600)
        count = len(coverage.read_text(encoding='utf-8').splitlines()) if coverage.is_file() else 0
        passed = process.returncode == 0
        version = args.neoforge or next(line.split('=', 1)[1].strip() for line in (repo / 'gradle.properties').read_text(encoding='utf-8').splitlines() if line.startswith('neoforge_version='))
        results = [row for row in results if (row['profile'], row.get('neoforge', version)) != (name, version)]
        results.append(dict(profile=name, neoforge=version, passed=passed, cases=count, jars=[jar.name for jar in jars], log=str(log)))
        report.write_text(json.dumps(results, indent=2), encoding='utf-8')
        print(('PASS ' if passed else 'FAIL ') + f'{name}: {count} cases; {log}', flush=True)
        if not passed:
            raise SystemExit(1)


if __name__ == '__main__':
    main()
